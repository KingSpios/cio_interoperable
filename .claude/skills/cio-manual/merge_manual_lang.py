"""Merge Interoperable Manual text into CIO's eight lang files.

Usage (from anywhere):
    python .claude/skills/cio-manual/merge_manual_lang.py ENTRIES.json [--dry-run]

ENTRIES.json:
    {
      "en_us": {"page.my_page.title": "...", "page.my_page.summary": "...", ...},
      "pt_br": {...}, "ru_ru": {...}, "fr_fr": {...}, "es_mx": {...}, "de_de": {...}, "pl_pl": {...}
  (+ optional "es_es"; left out, it is derived from es_mx by es_es_from_mx.py and printed for review)
    }

Keys are short: they get "createinteroperable.manual." in front, except keys that already
start with "item." / "block." / "createinteroperable." (written as given).

Checks before writing anything: every language has exactly en_us's keys, the same
%s / %1$s / %% placeholders, and an even number of '_' (highlight markers). Existing keys
are overwritten (reported). Files keep their exact format (indent 2, UTF-8, LF).
"""
import json
import re
import sys
from pathlib import Path

LANGS = ["en_us", "pt_br", "ru_ru", "fr_fr", "es_mx", "es_es", "de_de", "pl_pl"]
PREFIX = "createinteroperable.manual."
LANG_DIR = Path(__file__).resolve().parents[3] / "src/main/resources/assets/createinteroperable/lang"
PLACEHOLDER = re.compile(r"%(?:\d+\$)?s|%%")


def full(key: str) -> str:
    return key if key.startswith(("item.", "block.", "createinteroperable.")) else PREFIX + key


def main() -> int:
    if len(sys.argv) < 2:
        print(__doc__)
        return 2
    dry = "--dry-run" in sys.argv
    entries = json.loads(Path(sys.argv[1]).read_text(encoding="utf-8"))
    if "es_es" not in entries and "es_mx" in entries:
        sys.path.insert(0, str(Path(__file__).resolve().parent))
        from es_es_from_mx import mx_to_es
        entries["es_es"] = {k: mx_to_es(v) for k, v in entries["es_mx"].items()}
        print("es_es derived from es_mx (check context words: cuarto, llave, foco, linterna, piso):")
        for k, v in entries["es_es"].items():
            if v != entries["es_mx"][k]:
                print("  ", k, "=>", v)
    missing_langs = [l for l in LANGS if l not in entries]
    if missing_langs:
        print("Missing languages:", missing_langs)
        return 1
    langs = {l: {full(k): v for k, v in entries[l].items()} for l in LANGS}
    en = langs["en_us"]
    problems = []
    for lang, d in langs.items():
        for k in sorted(set(en) - set(d)):
            problems.append(f"{lang}: missing {k}")
        for k in sorted(set(d) - set(en)):
            problems.append(f"{lang}: extra {k}")
        for k, v in d.items():
            if k in en and sorted(PLACEHOLDER.findall(v)) != sorted(PLACEHOLDER.findall(en[k])):
                problems.append(f"{lang}: placeholders differ in {k}")
            if v.count("_") % 2:
                problems.append(f"{lang}: odd number of '_' in {k}")
    if problems:
        print("\n".join(problems))
        return 1
    for lang, d in langs.items():
        path = LANG_DIR / f"{lang}.json"
        current = json.loads(path.read_text(encoding="utf-8"))
        changed = [k for k in d if k in current and current[k] != d[k]]
        added = [k for k in d if k not in current]
        current.update(d)
        if not dry:
            path.write_text(json.dumps(current, indent=2, ensure_ascii=False) + "\n", encoding="utf-8", newline="\n")
        print(f"{lang}: +{len(added)} new, {len(changed)} overwritten{' (dry run)' if dry else ''}")
        for k in changed:
            print("   overwrote", k)
    return 0


if __name__ == "__main__":
    sys.exit(main())
