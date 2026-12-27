---
title: Privacy
description: What this site records when you read it, and how to turn that off.
---

What does this site record about you? Very little, and nothing that says who you are. We use it to
see which pages get read and where they lose people, not to know who's reading.

## No cookies, nothing that follows you

This site sets no cookies. It has no ads, no tracking pixels and nothing that follows you from one
site to another.

## What's counted

The site counts its visits with [Umami](https://umami.is), analytics without cookies, on our own
Umami instance, not a third-party analytics or ad service. For each page you open, it counts:

- the page, and the page you came from, if your browser says;
- your browser, operating system and kind of device, your screen size and your language;
- roughly where you are: the country, sometimes the region or city, worked out from your IP
  address.

Umami uses your IP address to work out where a visit comes from and to tell one visit from
another, and doesn't keep it. It knows no name, email or account, and what it keeps can't link a
visit here to you or to anything you do elsewhere. It counts page views, and nothing else: no
recordings of your visit, no clicks.

## What isn't kept

The counts are totals. Since nothing kept can identify you, there's nothing about you to look up
or delete.

Your browser keeps a few things for this site: which edition's docs you read, which tab you last
picked in a group, such as Gradle or Maven, and your choice of light or dark theme, if you pick
one. They stay in your browser and are never sent.

## Turning it off

Umami stops counting your visits to this site once your browser has this set. Open your browser's
developer console on any page here and enter:

```js
localStorage.setItem('umami.disabled', 1);
```

It holds for this site, in this browser, until you clear the site's data or enter
`localStorage.removeItem('umami.disabled')`. The page still loads Umami's script, but it sends
nothing about your visit. A content blocker that blocks Umami works too, and so does Do Not
Track: if your browser sends it, Umami counts nothing on this site.

## Who sees it

What Umami records is for this project, to make the docs better. It isn't sold, and it isn't
shared. The pages themselves are served by Cloudflare Pages.

Questions about any of this are welcome in
[mutastic's GitHub issues](https://github.com/mutastic/mutastic/issues).
