#!/usr/bin/env python3
"""Builds the blog, privacy page, sitemap, robots and feed into docs/ from tools/site/posts/*.html (stdlib only).
Run: python3 tools/site/build_site.py     Each post = 'key: value' header lines, a line '---', then HTML."""
import os, re, glob, html, datetime
ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
DOCS = os.path.join(ROOT, 'docs'); SITE = 'https://lockin.taiyebnirjhor.com'
DL = 'https://github.com/taiyebnirjhar/Days-left/releases/latest'
E = html.escape

def posts():
    out = []
    for f in glob.glob(os.path.join(ROOT, 'tools/site/posts/*.html')):
        head, body = open(f, encoding='utf-8').read().split('\n---\n', 1)
        m = dict(l.split(': ', 1) for l in head.strip().split('\n'))
        m['slug'] = os.path.basename(f)[:-5]; m['body'] = body.strip()
        m['words'] = len(re.sub('<[^>]+>', ' ', body).split())
        out.append(m)
    return sorted(out, key=lambda p: p['date'], reverse=True)

def nice(d): return datetime.date.fromisoformat(d).strftime('%-d %B %Y')

def page(title, desc, path, body, ld='', og_type='website'):
    url = SITE + path
    return f'''<!doctype html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>{E(title)}</title><meta name="description" content="{E(desc)}"><link rel="canonical" href="{url}">
<meta name="theme-color" content="#E0E0E0"><meta name="author" content="Taiyeb Nirjhor">
<meta property="og:type" content="{og_type}"><meta property="og:site_name" content="Lockin"><meta property="og:title" content="{E(title)}"><meta property="og:description" content="{E(desc)}"><meta property="og:url" content="{url}">
<meta property="og:image" content="{SITE}/img/og.png"><meta name="twitter:card" content="summary_large_image"><meta name="twitter:image" content="{SITE}/img/og.png">
<link rel="alternate" type="application/rss+xml" title="Lockin blog" href="/blog/feed.xml">
<link rel="icon" href="/icon.svg" type="image/svg+xml">
<link rel="preconnect" href="https://fonts.googleapis.com"><link rel="preconnect" href="https://fonts.gstatic.com" crossorigin>
<link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Inter:wght@300..800&family=IBM+Plex+Mono:wght@400;500&display=swap">
<link rel="stylesheet" href="/site.css?v=5">{ld}</head><body>
<a class="skip" href="#main">Skip to content</a>
<header><div class="wrap nav"><a class="logo" href="/"><img src="/icon.svg" alt="" width="34" height="34">Lockin</a>
<div class="nav-r"><nav class="links mono" id="menu" aria-label="Main"><a href="/#story">Story</a><a href="/#more">More</a><a href="/#author">Author</a><a href="/blog/">Blog</a><a href="/#install">Install</a></nav>
<a class="btn sm" href="{DL}" data-dl>Download</a>
<button class="menu-btn" id="menuBtn" type="button" aria-label="Menu" aria-expanded="false" aria-controls="menu"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"><path d="M4 7h16M4 12h16M4 17h16"/></svg></button></div></div></header>
<main id="main">{body}</main>
<footer><div class="wrap foot"><span>© 2026 Lockin · A personal app by Taiyeb Nirjhor</span><span><a href="/">Home</a> · <a href="/blog/">Blog</a> · <a href="/privacy.html">Privacy</a> · <a href="https://github.com/taiyebnirjhar/Days-left">Source</a></span></div></footer>
<script>(function(){{var b=document.getElementById("menuBtn"),m=document.getElementById("menu");function c(){{m.classList.remove("open");b.setAttribute("aria-expanded","false")}}b.onclick=function(e){{e.stopPropagation();var o=m.classList.toggle("open");b.setAttribute("aria-expanded",o)}};m.addEventListener("click",function(e){{if(e.target.closest("a"))c()}});document.addEventListener("click",c);addEventListener("keydown",function(e){{if(e.key==="Escape")c()}})}})()</script>
<script src="/analytics.js" defer></script></body></html>
'''

def card(p):
    return (f'<a class="post-card" href="/blog/{p["slug"]}/"><span class="meta">{nice(p["date"])} · {max(1, round(p["words"]/200))} min read</span>'
            f'<h3>{E(p["title"])}</h3><p>{E(p["description"])}</p><span class="more">Read the article →</span></a>')

def write(path, text):
    full = os.path.join(DOCS, path.lstrip('/')); os.makedirs(os.path.dirname(full), exist_ok=True)
    open(full, 'w', encoding='utf-8').write(text)

def main():
    ps = posts()
    # posts
    for i, p in enumerate(ps):
        others = [q for q in ps if q is not p][:3]
        ld = ('<script type="application/ld+json">{"@context":"https://schema.org","@graph":['
              '{"@type":"BlogPosting","headline":%s,"description":%s,"datePublished":"%s","dateModified":"%s","mainEntityOfPage":"%s/blog/%s/","image":"%s/img/og.png",'
              '"author":{"@type":"Person","name":"Taiyeb Nirjhor","url":"%s/#author","jobTitle":"Senior software engineer"},"publisher":{"@type":"Organization","name":"Lockin","logo":{"@type":"ImageObject","url":"%s/icon.svg"}}},'
              '{"@type":"BreadcrumbList","itemListElement":[{"@type":"ListItem","position":1,"name":"Home","item":"%s/"},{"@type":"ListItem","position":2,"name":"Blog","item":"%s/blog/"},{"@type":"ListItem","position":3,"name":%s}]}]}</script>'
              % (jstr(p['title']), jstr(p['description']), p['date'], p['date'], SITE, p['slug'], SITE, SITE, SITE, SITE, SITE, jstr(p['title'])))
        body = (f'<article class="article"><p class="crumbs"><a href="/">Home</a> / <a href="/blog/">Blog</a></p><h1>{E(p["title"])}</h1>'
                f'<p class="meta">By Taiyeb Nirjhor · {nice(p["date"])} · {max(1, round(p["words"]/200))} min read</p>'
                f'<p class="lede" style="margin-top:22px">{E(p["lede"])}</p>{p["body"]}'
                f'<div class="byline"><img src="/img/author.webp" alt="Taiyeb Nirjhor" width="48" height="48" loading="lazy"><p class="meta" style="margin:0">Written by <a href="/#author">Taiyeb Nirjhor</a>, senior software engineer and the developer of Lockin.</p></div></article>'
                f'<div class="related"><h2 style="font-size:28px">More to read</h2><div class="posts">{"".join(card(q) for q in others)}</div></div>')
        write(f'/blog/{p["slug"]}/index.html', page(p['title'] + ' | Lockin', p['description'], f'/blog/{p["slug"]}/', body, ld, 'article'))
    # blog index
    ld = ('<script type="application/ld+json">{"@context":"https://schema.org","@type":"Blog","name":"Lockin blog","url":"%s/blog/","author":{"@type":"Person","name":"Taiyeb Nirjhor"}}</script>' % SITE)
    body = ('<section style="padding-bottom:30px"><div class="wrap"><span class="eyebrow mono">Blog</span><h1 style="font-size:clamp(38px,6vw,72px);margin-top:18px">Read more. <em>Finish more.</em></h1>'
            '<p class="mute" style="max-width:36em;margin-top:16px;font-size:18px">Notes on reading, listening, focus and finishing what you start, by the maker of Lockin.</p>'
            f'<div class="posts">{"".join(card(p) for p in ps)}</div></div></section>')
    write('/blog/index.html', page('Blog | Lockin: reading, audiobooks and finishing books', 'Articles on reading along with audiobooks, reading in a second language and finishing books by a deadline.', '/blog/', body, ld))
    # feed
    items = ''.join(f'<item><title>{E(p["title"])}</title><link>{SITE}/blog/{p["slug"]}/</link><guid>{SITE}/blog/{p["slug"]}/</guid><pubDate>{datetime.date.fromisoformat(p["date"]).strftime("%a, %d %b %Y")} 08:00:00 GMT</pubDate><description>{E(p["description"])}</description></item>' for p in ps)
    write('/blog/feed.xml', f'<?xml version="1.0" encoding="UTF-8"?><rss version="2.0"><channel><title>Lockin blog</title><link>{SITE}/blog/</link><description>Reading, audiobooks and finishing books</description><language>en</language>{items}</channel></rss>')
    # privacy
    pv = ('<article class="article"><p class="crumbs"><a href="/">Home</a> / Privacy</p><h1>Privacy</h1><p class="lede">Short version: the Lockin app sends nothing anywhere. This website can count visits, but only if you say yes.</p>'
          '<h2>The Android app</h2><p>Lockin has no account, no ads and no servers of mine. Your books, audio, notes, habits and settings stay on your phone. The app connects to the internet only to download things you ask for (a speech or voice model, background sounds, an update) and to check for a new version on GitHub.</p>'
          '<h2>This website</h2><p>The site is static pages on GitHub Pages. If analytics is switched on, a banner asks first. If you say yes, the page may use Google Tag Manager or PostHog to count visits, download clicks and which sections are read. No ads, nothing is sold, and your choice is remembered in your browser. If your browser sends Do Not Track or Global Privacy Control, no analytics is loaded and you are not asked.</p>'
          '<p>You can change your mind: <a href="#" onclick="lockinConsentReset&&lockinConsentReset();return false">ask me again</a>.</p>'
          '<h2>Fonts and downloads</h2><p>The site loads fonts from Google Fonts, and the download button points to GitHub Releases, which see your IP address as any website does.</p>'
          '<h2>Contact</h2><p>Open an issue on <a href="https://github.com/taiyebnirjhar/Days-left/issues">GitHub</a>.</p></article>')
    write('/privacy.html', page('Privacy | Lockin', 'Lockin the app collects nothing. This website counts visits only with your consent.', '/privacy.html', pv))
    # sitemap + robots
    today = max(p['date'] for p in ps)
    urls = [('/', today, '1.0'), ('/blog/', today, '0.8'), ('/privacy.html', today, '0.2')] + [(f'/blog/{p["slug"]}/', p['date'], '0.7') for p in ps]
    write('/sitemap.xml', '<?xml version="1.0" encoding="UTF-8"?><urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">' + ''.join(f'<url><loc>{SITE}{u}</loc><lastmod>{d}</lastmod><priority>{pr}</priority></url>' for u, d, pr in urls) + '</urlset>')
    write('/robots.txt', f'User-agent: *\nAllow: /\nSitemap: {SITE}/sitemap.xml\n')
    # home page cards
    idx = os.path.join(DOCS, 'index.html'); s = open(idx, encoding='utf-8').read()
    s = re.sub(r'<!--POSTS-->.*?<!--/POSTS-->', lambda m: '<!--POSTS-->' + ''.join(card(p) for p in ps[:3]) + '<!--/POSTS-->', s, flags=re.S)
    open(idx, 'w', encoding='utf-8').write(s)
    print('built', len(ps), 'posts')

def jstr(x): return '"' + x.replace('\\', '\\\\').replace('"', '\\"') + '"'
main()
