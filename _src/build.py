#!/usr/bin/env python3
"""Build the project site. Run from the gh-pages checkout: python3 _src/build.py
Pages in _src/pages/ are hand-written HTML. The guides, changelog and credits are
taken from origin/main and rendered by GitHub (needs `gh`)."""
import json, pathlib, re, subprocess

ROOT = pathlib.Path(__file__).resolve().parent.parent
REPO = "druby-luke/thinksmart-android17-lineageos"
BLOB = f"https://github.com/{REPO}/blob/main/"
NAV = [("index", "Overview"), ("install", "Install"), ("changelog", "Releases"),
       ("hardware", "Hardware"), ("performance", "Performance"),
       ("internals", "How it works"), ("building", "Build"), ("extras", "Extras"),
       ("credits", "Credits")]
FROM_REPO = {"install": "docs/flashing.md", "building": "docs/building.md",
             "changelog": "CHANGELOG.md", "credits": "CREDITS.md"}
LOCAL = {v: k + ".html" for k, v in FROM_REPO.items()}


def git(*args):
    return subprocess.check_output(["git", "-C", str(ROOT), *args], text=True)


def rewrite(html, source):
    """Point the links of a repository file at site pages or at GitHub."""
    def repl(m):
        url = m.group(1)
        if re.match(r"(https?:|mailto:|#)", url):
            return m.group(0)
        path, _, frag = url.partition("#")
        parts = []
        for p in (pathlib.PurePosixPath(source).parent / path).parts:
            parts.pop() if p == ".." else parts.append(p)
        target = "/".join(parts)
        new = LOCAL.get(target, BLOB + target)
        return f'href="{new}{"#" + frag if frag else ""}"'
    return re.sub(r'href="([^"]*)"', repl, html)


def render(source):
    md = git("show", f"origin/main:{source}")
    html = subprocess.check_output(
        ["gh", "api", "markdown", "-f", "mode=markdown", "-F", "text=@-"],
        input=md, text=True)
    # GitHub's plain markdown mode gives headings no ids; add GitHub-style ones.
    def anchor(m):
        level, inner = m.group(1), m.group(2)
        inner = re.sub(r"<a [^>]*class=\"anchor\".*?</a>", "", inner, flags=re.S)
        text = re.sub(r"<[^>]+>", "", inner).strip().lower()
        slug = re.sub(r"[^\w\- ]", "", text).replace(" ", "-")
        return f'<h{level} id="{slug}">{inner}</h{level}>'
    html = re.sub(r'<div class="markdown-heading"[^>]*>(.*?)</div>', r"\1", html, flags=re.S)
    html = re.sub(r"<h([1-4])[^>]*>(.*?)</h\1>", anchor, html, flags=re.S)
    note = (f'<p class="note">This page is a copy of <a href="{BLOB}{source}">{source}</a>. '
            "If they differ, the file in the repository is right.</p>")
    return note + rewrite(html, source)


def main():
    git("fetch", "-q", "origin", "main")
    shell = (ROOT / "_src/shell.html").read_text()
    for name, title in NAV:
        body = (render(FROM_REPO[name]) if name in FROM_REPO
                else (ROOT / f"_src/pages/{name}.html").read_text())
        nav = "".join(
            f'<a href="{n}.html"{" aria-current=page" if n == name else ""}>{t}</a>'
            for n, t in NAV)
        page = (shell.replace("{{title}}", title).replace("{{nav}}", nav)
                .replace("{{body}}", body))
        (ROOT / f"{name}.html").write_text(page)
        print("built", name)


if __name__ == "__main__":
    main()
