"""Reading, writing and editing Android string resources for scripts/lokalise.py.

Meanings follow aapt: what Android shows for a string, so escaping and wrapping don't count as changes.
"""

import html
import re

# An element with the comment right above it, or any other comment, so commented-out elements never match.
ELEMENT = re.compile(
    r"(?:<!--(?P<comment>(?:(?!-->).)*)-->[ \t]*\n[ \t]*)?"
    r"<(?P<tag>string-array|string|plurals)(?=[\s/>])(?P<attributes>[^>]*?)(?:/>|>(?P<body>.*?)</(?P=tag)\s*>)"
    r"|<!--(?:(?!-->).)*-->",
    re.S,
)
ITEM = re.compile(r"<item\b(?P<attributes>[^>]*?)(?:/>|>(?P<body>.*?)</item\s*>)", re.S)
HEADER = '<?xml version="1.0" encoding="utf-8"?>\n<resources xmlns:tools="http://schemas.android.com/tools">\n'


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
                ) + repo_items[len(meaning):]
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
