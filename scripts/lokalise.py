#!/usr/bin/env python3
"""Syncs the app's translatable Android strings with the Quran Android project on Lokalise.

    scripts/lokalise.py push [--since REV] [--conflicts FILE]  upload English and translation changes; delete keys English dropped
    scripts/lokalise.py pull [--conflicts FILE]                write Lokalise's translations into the values-* files

Syncs every tracked res/values/*.xml file with a translatable <string>, <plurals> or <string-array>.
The repo owns English: a push replaces Lokalise's, and a pull never writes it. A push uploads a
translation the repo changed since REV if Lokalise still has REV's value or the English changed;
otherwise Lokalise's wins. Without REV, it only adds translations Lokalise lacks. A pull edits
translation files string by string and leaves the rest alone. FILE keeps the conflicts a push kept
Lokalise's side of until a pull applies them, so the pull can warn that it replaces the repo's
translation. Pushing outside the Lokalise workflow needs --force. Reads the API token from
LOKALISE_API_TOKEN.
"""

import argparse
import base64
import io
import json
import os
import re
import subprocess
import sys
import time
import urllib.error
import urllib.request
import zipfile
from pathlib import Path

from lokalise_files import HEADER, ITEM, by_item, element_text, elements, incomplete_plural, merged, upload_file, value, values

PROJECT_ID = os.environ.get("LOKALISE_PROJECT_ID", "845038106b19d2b88d0ca6.00924046")
API = f"https://api.lokalise.com/api2/projects/{PROJECT_ID}"
ROOT = Path(__file__).resolve().parent.parent
# values-* folder suffix to Lokalise language code; "" is English's plain values folder.
LANGUAGES = {
    "": "en", "ar": "ar", "az": "az", "bg": "bg", "bn": "bn", "bs": "bs", "cs": "cs", "da": "da", "de": "de",
    "el": "el", "es": "es_US", "et": "et", "fa": "fa", "fi": "fi", "fr": "fr", "hi": "hi", "hr": "hr",
    "hu": "hu", "in": "id", "it": "it", "ja": "ja", "kk": "kk", "ko": "ko", "ku": "ku_CKB", "lt": "lt",
    "lv": "lv", "ms": "ms", "nl": "nl", "pl": "pl", "ps": "ps_AF", "pt": "pt", "ro": "ro", "ru": "ru",
    "sk": "sk", "sl": "sl", "sq": "sq", "sr": "sr_Latn", "sv": "sv", "th": "th", "tr": "tr", "ug": "ug",
    "uk": "uk", "ur": "ur", "uz": "uz", "vi": "vi", "zh": "zh_CN",
}
TRANSLATIONS = [language for language in LANGUAGES if language]


def folder(language):
    return f"values-{language}" if language else "values"


def export_folder(language):
    return f"lokalise{language or 'en'}"


def lokalise_filename(base_file):
    """res/values/strings.xml is "res/%LANG_ISO%/strings.xml"; the language mapping names each folder."""
    return str(base_file).replace("/res/values/", "/res/%LANG_ISO%/")


def localized_file(base_file, language):
    return Path(str(base_file).replace("/res/values/", f"/res/{folder(language)}/"))


# MARK: - Lokalise API


def request(method, path, body=None):
    token = os.environ.get("LOKALISE_API_TOKEN") or sys.exit("Set LOKALISE_API_TOKEN.")
    data = None if body is None else json.dumps(body).encode()
    headers = {"X-Api-Token": token, "Accept": "application/json", "Content-Type": "application/json"}
    for attempt in range(6):
        try:
            with urllib.request.urlopen(urllib.request.Request(API + path, data, headers, method=method), timeout=120) as r:
                return json.load(r)
        except urllib.error.HTTPError as error:
            # Lokalise allows 6 requests a second and one concurrent request per token.
            retry = error.code == 429 or error.code >= 500
            problem = f"HTTP {error.code}: {error.read().decode(errors='replace')}"
        except (urllib.error.URLError, TimeoutError) as error:
            retry, problem = True, str(error)
        if not retry or attempt == 5:
            sys.exit(f"{method} {path.split('?')[0]}: {problem}")
        time.sleep(2**attempt)


def upload(language, base_file, content, *, tag_new_keys=False):
    body = {
        "data": base64.b64encode(content.encode()).decode(),
        "filename": lokalise_filename(base_file),
        "lang_iso": LANGUAGES[language],
        "skip_detect_lang_iso": True,
        # Keys like app_name exist in several files.
        "distinguish_by_file": True,
        "convert_placeholders": False,
        "detect_icu_plurals": False,
        "replace_modified": True,
        # Cleanup mode deletes every key missing from the file, other files' keys included.
        "cleanup_mode": False,
        "apply_tm": False,
        "use_automations": False,
    }
    if tag_new_keys:
        body |= {"tags": ["needs-review"], "tag_inserted_keys": True, "tag_updated_keys": False, "tag_skipped_keys": False}
    process = finished(request("POST", "/files/upload", body)["process"]["process_id"], f"{folder(language)}: {base_file}: upload")
    for file in process["details"]["files"]:
        print(
            f"{folder(language)}: {base_file}: {file['key_count_inserted']} inserted, "
            f"{file['key_count_updated']} updated, {file['key_count_skipped']} skipped"
        )


def finished(process_id, what, *, empty_on_message=None):
    """The finished process; None if it failed with empty_on_message in its message."""
    deadline = time.monotonic() + 600
    while time.monotonic() < deadline:
        process = request("GET", f"/processes/{process_id}")["process"]
        if process["status"] == "finished":
            return process
        if process["status"] in ("failed", "cancelled"):
            if empty_on_message and empty_on_message in (process.get("message") or ""):
                return None
            sys.exit(f"{what} {process['status']}: {process.get('message', '')}")
        time.sleep(1)
    sys.exit(f"{what} {process_id} did not finish in 10 minutes.")


def download(base_files):
    """Lokalise's text of each synced file by (base file, language); None where it exported nothing."""
    body = {
        "format": "xml",
        "original_filenames": True,
        "directory_prefix": "",
        "filter_filenames": [lokalise_filename(base_file) for base_file in base_files],
        "filter_langs": list(LANGUAGES.values()),
        # Lokalise rewrites mapped names with hyphens or underscores, such as values-uz to values-ruz.
        "language_mapping": [
            {"original_language_iso": code, "custom_language_iso": export_folder(language)} for language, code in LANGUAGES.items()
        ],
        # Skipping untranslated strings would also drop untranslated array items and shift the rest.
        "export_empty_as": "empty",
        "export_sort": "first_added",
        "include_description": False,
        "indentation": "2sp",
    }
    # The project is too big for the synchronous export. An empty project has nothing to export.
    process_id = request("POST", "/files/async-download", body)["process_id"]
    exported = finished(process_id, "Export", empty_on_message="No keys")
    if exported is None:
        return {(base_file, language): None for base_file in base_files for language in LANGUAGES}
    with urllib.request.urlopen(exported["details"]["download_url"], timeout=300) as response:
        bundle = zipfile.ZipFile(io.BytesIO(response.read()))
    names = set(bundle.namelist())
    return {
        (base_file, language): bundle.read(path).decode() if path in names else None
        for base_file in base_files
        for language in LANGUAGES
        for path in [str(base_file).replace("/res/values/", f"/res/{export_folder(language)}/")]
    }


def plural_forms():
    """The plural categories Lokalise keeps, by values-* folder suffix."""
    codes = {code: language for language, code in LANGUAGES.items()}
    languages = request("GET", "/languages?limit=500")["languages"]
    return {codes[entry["lang_iso"]]: set(entry["plural_forms"]) for entry in languages if entry["lang_iso"] in codes}


def entries_to_upload(base, lokalise, repo, *, new_keys=frozenset(), english_changed=frozenset()):
    """The keys whose repo translation Lokalise should take, and the keys both changed since base.

    Uploads a key new to Lokalise, or one it lacks when there's no base, and a key the repo changed
    since base if Lokalise still has base's value or its English changed. A translation a reviewer
    cleared stays cleared.
    """
    upload, conflicts = [], []
    for key, current in repo.items():
        if current == lokalise.get(key):
            continue
        if key not in lokalise and (base is None or key in new_keys):
            upload.append(key)
        elif base is None:
            conflicts.append(key)
        elif current == base.get(key):
            continue
        elif lokalise.get(key) == base.get(key) or key in english_changed:
            upload.append(key)
        else:
            conflicts.append(key)
    return upload, conflicts


def unresolved(conflicts, uploaded, repo, lokalise):
    """The conflicted keys a pull would still change: in the repo, not uploaded, and unlike Lokalise's."""
    return sorted(key for key in conflicts if key in repo and key not in uploaded and repo[key] != lokalise.get(key))


def replaced(keys, current, text, forms):
    """The keys whose translation differs between current and text."""
    before, after = (by_item(values(file or "<resources/>", forms)) for file in (current, text))
    return sorted(key for key in keys if before.get(key) != after.get(key))


def lokalise_key_names(text):
    """Lokalise's key names for a file: each string and plural, and "name[i]" for each array item."""
    names = set()
    for name, (tag, _, raw, _) in elements(text).items():
        names.add(name)
        if tag == "string-array":
            names |= {f"{name}[{index}]" for index in range(len(ITEM.findall(raw)))}
    return names


def keys_to_delete(keys, english_names):
    """Lokalise keys of a synced file that its English no longer has; other files' keys never."""
    by_filename = {lokalise_filename(base_file): names for base_file, names in english_names.items()}
    return [
        key
        for key in keys
        if key["filenames"].get("android") in by_filename
        and key["key_name"]["android"] not in by_filename[key["filenames"]["android"]]
    ]


# MARK: - Repository


def warn(message):
    """A GitHub Actions warning, also kept in the LOKALISE_WARNINGS file so the workflow can fail on it."""
    print(f"::warning::{message}")
    if os.environ.get("LOKALISE_WARNINGS"):
        with open(os.environ["LOKALISE_WARNINGS"], "a", encoding="utf-8") as file:
            file.write(message + "\n")


def read_conflicts(path):
    """The keys of each translation file a push kept Lokalise's translation of, from path's "file<TAB>key" lines."""
    conflicts = {}
    if path and os.path.exists(path):
        with open(path, encoding="utf-8") as file:
            for line in file.read().splitlines():
                if "\t" in line:
                    name, key = line.split("\t", 1)
                    conflicts.setdefault(name, set()).add(key)
    return conflicts


def write_conflicts(path, conflicts):
    with open(path, "w", encoding="utf-8") as file:
        file.writelines(f"{name}\t{key}\n" for name, key in conflicts)


def git(*arguments):
    return subprocess.run(["git", *arguments], cwd=ROOT, capture_output=True, text=True)


def base_files():
    """Tracked res/values/*.xml files with a translatable string, plurals or string-array."""
    tracked = git("ls-files", "*/res/values/*.xml").stdout.split()
    return sorted(Path(path) for path in tracked if elements((ROOT / path).read_text(encoding="utf-8")))


def read(path, revision=None):
    """The file's text, or None when it doesn't exist."""
    if revision is None:
        if not (ROOT / path).exists():
            return None
        with open(ROOT / path, encoding="utf-8", newline="") as file:
            return file.read().replace("\r\n", "\n")
    shown = git("show", f"{revision}:{path}")
    return shown.stdout if shown.returncode == 0 else None


def differing_keys(old, new):
    return sorted(key for key in old.keys() | new.keys() if old.get(key) != new.get(key))


# MARK: - Commands


def push(since, max_deletions, force, conflicts_path=None):
    if os.environ.get("GITHUB_ACTIONS") != "true" and not force:
        sys.exit("The Lokalise workflow pushes main. Pass --force to push this checkout's files.")
    if since and git("merge-base", "--is-ancestor", since, "HEAD").returncode != 0:
        print(f"{since} isn't in this branch's history; pushing without a base.")
        since = None
    files = base_files()
    forms = plural_forms()
    lokalise = download(files)
    carried = read_conflicts(conflicts_path)
    pending = []
    # Plan every upload before making any, so a push without a base can stop before it changes anything.
    plans = []
    for base_file in files:
        english = elements(read(base_file))
        # Arrays merge item by item, as Lokalise keys them, so an edit to one item leaves the others.
        english_values = by_item(values(read(base_file), forms[""]))
        new_keys = set(english_values) - set(by_item(values(lokalise[base_file, ""], forms[""])))
        old_english = by_item(values(read(base_file, since), forms[""])) if since else None
        english_changed = {key for key, text in english_values.items() if old_english is not None and old_english.get(key) != text}
        translations = []
        for language in TRANSLATIONS:
            path = localized_file(base_file, language)
            current = read(path)
            if current is None:
                continue
            repo = {key: text for key, text in values(current, forms[language]).items() if key in english}
            repo_items = by_item(repo)
            lokalise_items = by_item(values(lokalise[base_file, language], forms[language]))
            keys, conflicts = entries_to_upload(
                by_item(values(read(path, since), forms[language])) if since else None,
                lokalise_items,
                repo_items,
                new_keys=new_keys,
                english_changed=english_changed,
            )
            # A conflict stays until the repo and Lokalise agree, so every pull that applies it says so.
            pending += [(str(path), key) for key in unresolved(carried.get(str(path), set()) | set(conflicts), keys, repo_items, lokalise_items)]
            translations.append((language, path, current, repo, keys, conflicts))
        plans.append((base_file, english, translations))
    require_base(since, [f"{path}: {key}" for _, _, translations in plans for _, path, _, _, _, conflicts in translations for key in conflicts])
    for base_file, english, translations in plans:
        upload("", base_file, upload_file(english.items(), with_comments=True), tag_new_keys=True)
        for language, path, current, repo, keys, conflicts in translations:
            for key in sorted(conflicts):
                warn(f"{path}: kept Lokalise's translation of `{key}`, changed there and in the repo")
            for key in sorted(key for key, meaning in repo.items() if incomplete_plural(meaning, language)):
                warn(f"{path}: `{key}` lacks a plural form Android needs for some whole numbers, so it throws")
            if keys:
                chosen = upload_elements(keys, elements(current), elements(lokalise[base_file, language]))
                upload(language, base_file, upload_file(chosen, with_comments=False))
    delete_removed_keys(files, max_deletions)
    if conflicts_path:
        write_conflicts(conflicts_path, pending)


def require_base(since, differences):
    """Stop a push without a base when translations differ: it can't tell whose edit is newer."""
    if since is None and differences:
        sys.exit(
            f"No base to merge from, and {len(differences)} translations differ between the repo and Lokalise, "
            f"such as {', '.join(differences[:5])}. Run the Lokalise workflow by hand with since set to the "
            "commit Lokalise was last synced with, or push with --since, so the newer edit wins."
        )


def upload_elements(keys, current, exported):
    """The elements to upload for keys. An array sends Lokalise's items but for the ones it should take."""
    plain, items = [], {}
    for key in keys:
        match = re.fullmatch(r"(.+)\[(\d+)\]", key)
        if match and current.get(match[1], ("",))[0] == "string-array":
            items.setdefault(match[1], set()).add(int(match[2]))
        else:
            plain.append((key, current[key]))
    for name, indexes in items.items():
        lokalise_items = value(exported[name]) if name in exported else ()
        meaning = tuple(
            item if index in indexes or index >= len(lokalise_items) else lokalise_items[index]
            for index, item in enumerate(value(current[name]))
        )
        plain.append((name, ("string-array", "", element_text("string-array", f'<string-array name="{name}">', meaning), None)))
    return plain


def delete_removed_keys(files, max_deletions):
    keys = request("GET", "/keys?filter_platforms=android&limit=5000")["keys"]
    if len(keys) >= 5000:
        sys.exit("The project has 5000 keys or more; page through them before deleting any.")
    removed = keys_to_delete(keys, {base_file: lokalise_key_names(read(base_file)) for base_file in files})
    if not removed:
        return
    names = ", ".join(sorted(f"{key['filenames']['android']}:{key['key_name']['android']}" for key in removed))
    if len(removed) > max_deletions:
        sys.exit(f"Refusing to delete {len(removed)} keys (limit {max_deletions}): {names}")
    request("DELETE", "/keys", {"keys": [key["key_id"] for key in removed]})
    print(f"Deleted {len(removed)} keys English no longer has: {names}")


def pull(conflicts_path=None):
    files = base_files()
    forms = plural_forms()
    english_forms = forms[""]
    conflicts = read_conflicts(conflicts_path)
    lokalise = download(files)
    # Lokalise behind the repo would drop the repo's newest strings.
    for base_file in files:
        differing = differing_keys(values(read(base_file), english_forms), values(lokalise[base_file, ""], english_forms))
        if differing:
            sys.exit(
                f"Lokalise's English {base_file} differs from the repo's in {', '.join(differing[:10])}. "
                "Run the Lokalise workflow, which pushes main first."
            )
    changed = 0
    for base_file in files:
        english_names = list(elements(read(base_file)))
        for language in TRANSLATIONS:
            path = localized_file(base_file, language)
            current, exported = read(path), lokalise[base_file, language]
            # A language missing from the export would read as every string removed.
            if exported is None or (current is None and not values(exported)):
                continue
            shadowed = set(values(exported)) & set(elements(current, translatable_only=False)) - set(elements(current))
            for name in sorted(shadowed & set(english_names)):
                warn(f"{path}: kept `{name}`, which this file sets as a reference or untranslatable, over Lokalise's")
            empty = HEADER + "</resources>\n"
            text = merged(current or empty, exported, english_names, language)
            for key in replaced(conflicts.get(str(path), ()), current, text, forms[language]):
                warn(f"{path}: the pull replaces the repo's `{key}` with Lokalise's, which a push kept when both had changed")
            if text != current and not (current is None and text == empty):
                (ROOT / path).parent.mkdir(parents=True, exist_ok=True)
                crlf = current is not None and b"\r\n" in (ROOT / path).read_bytes()
                with open(ROOT / path, "w", encoding="utf-8", newline="\r\n" if crlf else "\n") as file:
                    file.write(text)
                changed += 1
    print(f"Updated {changed} translation files from Lokalise.")


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    commands = parser.add_subparsers(dest="command", required=True)
    push_parser = commands.add_parser("push")
    push_parser.add_argument("--since", help="the last revision pushed; translations the repo changed after it merge in")
    push_parser.add_argument("--max-deletions", type=int, default=20)
    push_parser.add_argument("--force", action="store_true", help="push outside the Lokalise workflow")
    pull_parser = commands.add_parser("pull")
    for command in (push_parser, pull_parser):
        command.add_argument("--conflicts", help="conflicts kept for the pull to report; a push updates the file")
    arguments = parser.parse_args()
    if arguments.command == "push":
        push(arguments.since, arguments.max_deletions, arguments.force, arguments.conflicts)
    else:
        pull(arguments.conflicts)


if __name__ == "__main__":
    main()
