#!/usr/bin/env python3
"""Collects the open-source notices that Google Play services and ML Kit libraries carry.

Google's libraries ship the licenses of the open-source software inside them as third_party_licenses.json and
third_party_licenses.txt at the top of each AAR, where the build never looks. This script gathers them into one text file
that the app shows on its licenses screen. To keep that file small:
- When libraries list a piece of software with different texts (one per version they were built with), only the
  longest is kept.
- Copies of the standard terms of the Apache License 2.0, which the app shows in full elsewhere, become one line
  that names the license. Copyright lines around them stay.

Run it again whenever a Google dependency changes:

    ./gradlew :app:dependencies --configuration releaseRuntimeClasspath > build/release-deps.txt
    python3 tools/licenses/google_notices.py build/release-deps.txt app/src/main/assets/licenses/google-notices.txt

It reads the AARs from Gradle's cache ($GRADLE_USER_HOME, or ~/.gradle), so run Gradle first.

Output format: each piece of software starts with a line of dashes and a line with its name, then its license.
"""
import glob
import json
import os
import re
import sys
import zipfile

RULE = "-" * 40
HERE = os.path.dirname(os.path.abspath(__file__))
APACHE_TEXT = os.path.join(HERE, "../../app/src/main/assets/licenses/apache-2.0.txt")
APACHE_TERMS = re.compile(
    r"Apache License\s+Version 2\.0, January 2004\s+http://www\.apache\.org/licenses/\s+"
    r"TERMS AND CONDITIONS FOR USE, REPRODUCTION, AND DISTRIBUTION.*?END OF TERMS AND CONDITIONS",
    re.S,
)
APACHE_APPENDIX = re.compile(r"\s*APPENDIX: How to apply the Apache License to your work\..*?limitations under the License\.", re.S)
APACHE_NAMED = "Licensed under the Apache License, Version 2.0 (http://www.apache.org/licenses/LICENSE-2.0)."


def words(text):
    return " ".join(text.split())


def shorten(text, apache_terms):
    """text with each unchanged copy of the Apache License 2.0's terms, and its unfilled appendix, as one line."""
    def named(match):
        if words(match.group(0)) != apache_terms:
            return match.group(0)
        rest = text[match.end():]
        appendix = APACHE_APPENDIX.match(rest)
        named.skip = appendix.end() if appendix and "[name of copyright owner]" in appendix.group(0) else 0
        return APACHE_NAMED

    parts = []
    position = 0
    for match in APACHE_TERMS.finditer(text):
        if match.start() < position:
            continue
        named.skip = 0
        parts.append(text[position:match.start()].rstrip(" \t"))
        parts.append(f"\n\n{named(match)}\n\n")
        position = match.end() + named.skip
    parts.append(text[position:])
    lines = [line.rstrip() for line in "".join(parts).split("\n")]
    return re.sub(r"\n{3,}", "\n\n", "\n".join(lines)).strip("\n")


def resolved_modules(report):
    """group, artifact and version of every module in a Gradle dependency report, as resolved."""
    modules = set()
    for match in re.finditer(r"--- ([\w.\-]+):([\w.\-]+):([\w.\-]+)(?: -> ([\w.\-]+))?", report):
        group, artifact, version, resolved = match.groups()
        modules.add((group, artifact, resolved or version))
    return sorted(modules)


def notices(aar):
    """(name, text) for each piece of software the AAR lists, in its order."""
    with zipfile.ZipFile(aar) as archive:
        names = archive.namelist()
        if "third_party_licenses.json" not in names or "third_party_licenses.txt" not in names:
            return []
        index = json.loads(archive.read("third_party_licenses.json"))
        texts = archive.read("third_party_licenses.txt")
    return [
        (name, texts[place["start"]:place["start"] + place["length"]].decode("utf-8").strip("\n"))
        for name, place in index.items()
    ]


def main(report_path, out_path):
    cache = os.path.join(os.environ.get("GRADLE_USER_HOME", os.path.expanduser("~/.gradle")), "caches/modules-2/files-2.1")
    with open(report_path, encoding="utf-8") as report:
        modules = resolved_modules(report.read())
    if not modules:
        sys.exit(f"No dependencies found in {report_path}")
    with open(APACHE_TEXT, encoding="utf-8") as apache:
        apache_terms = words(APACHE_TERMS.search(apache.read()).group(0))
    found = {}
    sources = 0
    for group, artifact, version in modules:
        for aar in sorted(glob.glob(f"{cache}/{group}/{artifact}/{version}/*/{artifact}-{version}.aar"))[:1]:
            listed = notices(aar)
            sources += bool(listed)
            for name, text in listed:
                if len(text) > len(found.get(name, "")):
                    found[name] = text
    with open(out_path, "w", encoding="utf-8", newline="\n") as out:
        for name in sorted(found, key=str.casefold):
            out.write(f"{RULE}\n{name}\n\n{shorten(found[name], apache_terms)}\n\n")
    print(f"{len(found)} notices from {sources} libraries -> {out_path}")


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    main(sys.argv[1], sys.argv[2])
