#!/usr/bin/env python3
"""Syncs the app's translatable Android strings with the Quran Android project on Lokalise.

    scripts/lokalise.py push [--since REV]  upload English and translation changes; delete keys English dropped
    scripts/lokalise.py pull                write Lokalise's translations into the values-* files

Syncs every tracked res/values/*.xml file with a translatable <string>, <plurals> or <string-array>.
The repo owns English: a push replaces Lokalise's, and a pull never writes it. A push uploads a
translation the repo changed since REV if Lokalise still has REV's value or the English changed;
otherwise Lokalise's wins. Without REV, it only adds translations Lokalise lacks. A pull edits
translation files string by string and leaves the rest alone. Pushing outside the Lokalise
workflow needs --force. Reads the API token from LOKALISE_API_TOKEN.
"""

import argparse
import base64
import html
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
# An element with the comment right above it, or any other comment, so commented-out elements never match.
ELEMENT = re.compile(
    r"(?:<!--(?P<comment>(?:(?!-->).)*)-->[ \t]*\n[ \t]*)?"
    r"<(?P<tag>string-array|string|plurals)(?=[\s/>])(?P<attributes>[^>]*?)(?:/>|>(?P<body>.*?)</(?P=tag)\s*>)"
    r"|<!--(?:(?!-->).)*-->",
    re.S,
)
ITEM = re.compile(r"<item\b(?P<attributes>[^>]*?)(?:/>|>(?P<body>.*?)</item\s*>)", re.S)
HEADER = '<?xml version="1.0" encoding="utf-8"?>\n<resources xmlns:tools="http://schemas.android.com/tools">\n'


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


# MARK: - Resource files


def elements(text, *, translatable_only=True):
    """The file's elements by name: (tag, comment, raw text, (start, end, start with comment)).

    translatable_only skips untranslatable strings and references such as @string/cancel.
    """
    found = {}
    for match in ELEMENT.finditer(text or ""):
        if not match["tag"]:
            continue
        attributes = match["attributes"]
        if translatable_only and re.search(r'\btranslatable\s*=\s*"false"', attributes):
            continue
        if translatable_only and match["tag"] == "string" and re.match(r"\s*[@?]", match["body"] or ""):
            continue
        name = re.search(r'\bname\s*=\s*"([^"]*)"', attributes)
        if name:
            start = match.start("tag") - 1
            comment = match["comment"] or ""
            # A commented-out element above isn't this element's description.
            if re.search(r"<(string|plurals|string-array)\b", comment):
                comment, span = "", (start, match.end(), start)
            else:
                span = (start, match.end(), match.start())
            found[name[1]] = (match["tag"], comment.strip(), text[start : match.end()], span)
    return found


def android_text(raw):
    """What Android shows for a string body, so escaping and line wrapping don't count as changes.

    Like aapt, outside double quotes whitespace runs become one space and the ends trim.
    """
    raw = re.sub(r"<!\[CDATA\[(.*?)\]\]>", lambda match: html.escape(match[1], quote=False), raw, flags=re.S)
    text, quoted, index = [], False, 0
    escapes = {"n": "\n", "t": "\t"}
    source = html.unescape(raw)
    while index < len(source):
        character = source[index]
        if character == "\\" and index + 1 < len(source):
            following = source[index + 1]
            if following == "u" and re.fullmatch(r"[0-9a-fA-F]{4}", source[index + 2 : index + 6]):
                text.append(chr(int(source[index + 2 : index + 6], 16)))
                index += 6
                continue
            text.append(escapes.get(following, following))
            index += 2
            continue
        if character == '"':
            quoted = not quoted
        # aapt collapses ASCII whitespace only; a no-break space stays.
        elif character in " \t\n\r" and not quoted:
            # A collapsed run, marked so only these trim at the ends.
            if text and text[-1] != "\0":
                text.append("\0")
        else:
            text.append(character)
        index += 1
    return "".join(text).strip("\0").replace("\0", " ")


def escaped(text):
    """A string body Android reads back as exactly text, with nothing for another parser to misread."""
    body = text.replace("\\", "\\\\").replace('"', '\\"').replace("'", "\\'").replace("\n", "\\n").replace("\t", "\\t")
    body = html.escape(body, quote=False)
    # Android would trim and collapse these spaces.
    body = re.sub(r"^ | (?= )| $", r"\\u0020", body)
    return "\\" + body if body[:1] in ("@", "?") else body


def element_text(tag, opening, meaning, indent="  "):
    """An element from its opening tag and meaning, as value() reads it."""
    if tag == "string":
        return f"{opening}{escaped(meaning)}</string>"
    items = "".join(
        f'\n{indent}  <item quantity="{quantity}">{escaped(text)}</item>' if quantity else f"\n{indent}  <item>{escaped(text)}</item>"
        for quantity, text in meaning
    )
    return f"{opening}{items}\n{indent}</{tag}>"


def opening_tag(element):
    return re.sub(r"\s*/>$", ">", re.match(r"<[^>]*>", element[2])[0])


def value(element, forms=None):
    """An element's meaning: a string's text, a plural's text per category, an array's items."""
    tag, _, raw, _ = element
    body = re.sub(r"^<[^>]*>|</[^>]*>$", "", raw.strip(), flags=re.S) if not raw.rstrip().endswith("/>") else ""
    if tag == "string":
        return android_text(body)
    items = []
    for item in ITEM.finditer(body):
        quantity = re.search(r'\bquantity\s*=\s*"([^"]*)"', item["attributes"])
        if tag == "plurals" and forms is not None and quantity and quantity[1] not in forms:
            continue
        text = android_text(item["body"] or "")
        # An empty plural form is an untranslated one.
        if tag == "plurals" and not text:
            continue
        items.append((quantity[1] if quantity else "", text))
    return tuple(items)


def untranslated(meaning):
    return meaning == "" or meaning == () or (isinstance(meaning, tuple) and all(not text for _, text in meaning))


def comparable(meaning):
    """meaning without the untranslated items Lokalise exports at the end of an array."""
    if isinstance(meaning, tuple) and meaning and meaning[0][0] == "":
        items = list(meaning)
        while items and not items[-1][1]:
            items.pop()
        return tuple(items)
    return meaning


# Languages whose whole numbers all fall under one, few or many, so only fractions use "other".
NO_WHOLE_NUMBER_OTHER = {"pl", "ru", "uk"}


def incomplete_plural(meaning, language):
    """Whether a plural lacks a form Android needs for some whole number in this language.

    Android falls back to "other" for a missing form and throws when "other" is missing too.
    """
    if not (isinstance(meaning, tuple) and meaning and meaning[0][0] != ""):
        return False
    forms = set(dict(meaning))
    return "other" not in forms and (language not in NO_WHOLE_NUMBER_OTHER or not {"one", "few", "many"} <= forms)


def partial_array(meaning):
    """Whether an array has untranslated items: Android shows those blank, where a missing array falls back."""
    return isinstance(meaning, tuple) and bool(meaning) and meaning[0][0] == "" and any(not text for _, text in meaning)


def by_item(meanings):
    """meanings with each array split into its translated items, keyed "name[i]" as Lokalise keys them."""
    split = {}
    for name, meaning in meanings.items():
        if isinstance(meaning, tuple) and meaning and meaning[0][0] == "":
            split |= {f"{name}[{index}]": text for index, (_, text) in enumerate(meaning) if text}
        else:
            split[name] = meaning
    return split


def values(text, forms=None):
    """The file's translated elements' meanings by name; Lokalise exports untranslated ones empty."""
    return {
        name: comparable(meaning) for name, element in elements(text).items() if not untranslated(meaning := value(element, forms))
    }


def upload_file(chosen, *, with_comments):
    lines = []
    for name, (tag, comment, raw, _) in chosen:
        if with_comments and comment:
            lines.append(f"  <!-- {comment} -->")
        # Lokalise reads quotes and line breaks literally where Android doesn't, so send what Android shows.
        lines.append("  " + element_text(tag, f'<{tag} name="{name}">', value((tag, comment, raw, None))))
    return HEADER + "\n".join(lines) + "\n</resources>\n"


def merged(current, exported, english_names, language):
    """current with its synced strings added, changed or removed to match exported's.

    A removed string's comment goes with it. Strings English lacks, untranslatable ones, other
    resources, and plurals Lokalise has without the "other" Android needs stay as they are.
    """
    exported_elements = {name: element for name, element in elements(exported).items() if not untranslated(value(element))}
    incomplete = {name for name, element in exported_elements.items() if incomplete_plural(value(element), language)}
    lokalise = {name: element for name, element in exported_elements.items() if name not in incomplete}
    present = elements(current)
    first = min((element[3][0] for element in present.values()), default=None)
    indent = current[current.rfind("\n", 0, first) + 1 : first] if first is not None else "  "
    added_indent = indent if indent.strip() == "" else "  "
    text = current
    # Replace and remove from the end, so earlier spans stay valid.
    for name, element in sorted(present.items(), key=lambda item: item[1][3][0], reverse=True):
        if name not in english_names or name in incomplete:
            continue
        start, end, comment_start = element[3]
        if name not in lokalise:
            start = comment_start
            line_start = text.rfind("\n", 0, start) + 1
            line_end = text.find("\n", end)
            if text[line_start:start].strip() == "" and (line_end == -1 or text[end:line_end].strip() == ""):
                start, end = line_start, (line_end + 1 if line_end != -1 else end)
            text = text[:start] + text[end:]
        else:
            meaning = value(lokalise[name])
            if element[0] == "string-array":
                # Lokalise keys array items by position; one it lacks keeps the repo's, as items don't fall back.
                repo_items = value(element)
                meaning = tuple(
                    item if item[1] or index >= len(repo_items) else repo_items[index] for index, item in enumerate(meaning)
                )
            if comparable(value(element)) != comparable(meaning):
                indent = text[text.rfind("\n", 0, start) + 1 : start]
                indent = indent if indent.strip() == "" else "  "
                text = text[:start] + element_text(element[0], opening_tag(element), meaning, indent) + text[end:]
    added = [
        element_text(lokalise[name][0], f'<{lokalise[name][0]} name="{name}">', value(lokalise[name]), added_indent)
        for name in english_names
        # A name the file has in any form, such as a reference or an untranslatable string, isn't added again.
        if name in lokalise
        and name not in elements(current, translatable_only=False)
        and not partial_array(value(lokalise[name]))
    ]
    if added:
        closing = text.rfind("</resources>")
        head = text[:closing].rstrip(" \t")
        head += "" if head.endswith("\n") else "\n"
        text = head + "".join(f"{added_indent}{raw}\n" for raw in added) + text[closing:]
    return text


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


def push(since, max_deletions, force):
    if os.environ.get("GITHUB_ACTIONS") != "true" and not force:
        sys.exit("The Lokalise workflow pushes main. Pass --force to push this checkout's files.")
    if since and git("merge-base", "--is-ancestor", since, "HEAD").returncode != 0:
        print(f"{since} isn't in this branch's history; only adding translations Lokalise lacks.")
        since = None
    files = base_files()
    forms = plural_forms()
    lokalise = download(files)
    for base_file in files:
        english = elements(read(base_file))
        # Arrays merge item by item, as Lokalise keys them, so an edit to one item leaves the others.
        english_values = by_item(values(read(base_file), forms[""]))
        new_keys = set(english_values) - set(by_item(values(lokalise[base_file, ""], forms[""])))
        old_english = by_item(values(read(base_file, since), forms[""])) if since else None
        english_changed = {key for key, text in english_values.items() if old_english is not None and old_english.get(key) != text}
        upload("", base_file, upload_file(english.items(), with_comments=True), tag_new_keys=True)
        for language in TRANSLATIONS:
            path = localized_file(base_file, language)
            current = read(path)
            if current is None:
                continue
            repo = {key: text for key, text in values(current, forms[language]).items() if key in english}
            keys, conflicts = entries_to_upload(
                by_item(values(read(path, since), forms[language])) if since else None,
                by_item(values(lokalise[base_file, language], forms[language])),
                by_item(repo),
                new_keys=new_keys,
                english_changed=english_changed,
            )
            for key in sorted(conflicts):
                print(f"::warning::{path}: kept Lokalise's translation of {key}, changed there and in the repo")
            for key in sorted(key for key, meaning in repo.items() if incomplete_plural(meaning, language)):
                print(f"::warning::{path}: {key} lacks a plural form Android needs for some whole numbers, so it throws")
            if keys:
                chosen = upload_elements(keys, elements(current), elements(lokalise[base_file, language]))
                upload(language, base_file, upload_file(chosen, with_comments=False))
    delete_removed_keys(files, max_deletions)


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


def pull():
    files = base_files()
    english_forms = plural_forms()[""]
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
                print(f"::warning::{path}: kept {name}, which this file sets as a reference or untranslatable, over Lokalise's")
            empty = HEADER + "</resources>\n"
            text = merged(current or empty, exported, english_names, language)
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
    commands.add_parser("pull")
    arguments = parser.parse_args()
    if arguments.command == "push":
        push(arguments.since, arguments.max_deletions, arguments.force)
    else:
        pull()


if __name__ == "__main__":
    main()
