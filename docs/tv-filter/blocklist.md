# TV Content Filter — Mo's household rules (decided 18 Dec 2026)

Purpose: applied to the Afnon home rows fed from Mo's own IPTV playlist (Xtream/M3U),
and mirrored in UXP's own parental controls where UXP supports them.
Rule: blocked groups are never imported at all; title filters run on every remaining item;
the Kids section is whitelist-only; filter settings are PIN-locked.

## 1. Block ENTIRELY — adult / +18 (groups never imported)
Group names (any match, case-insensitive): adult, adults, xxx, 18+, +18, for adults,
erotic, erotica, porn, sex, pink, late night, mature, nsfw, playboy, penthouse,
hustler, brazzers, dorcel, vivid, للكبار, كبار فقط, اباحي, إباحي
Channels (block by name anywhere): Playboy TV, Penthouse, Hustler TV, Brazzers TV,
Venus, Blue Hustler, Private TV, Dorcel TV, Marc Dorcel, Vivid TV, Redlight,
Evil Angel, Exxxotica, Babes TV, Miami TV (adult bouquet listings)
Title keywords EN: xxx, porn, sex, erotic, nude, naked, hardcore, softcore,
striptease, seduction, lust, "fifty shades", after dark, girls gone
Title keywords AR: إباحي, اباحي, للكبار, كبار فقط, عري, إغراء, اغراء, ساخن (في سياق أفلام الكبار)

## 2. Block ENTIRELY — horror & violence
Group names: horror, terror, رعب
Title keywords EN: horror, terror, nightmare, massacre, slaughter, gore, bloody,
exorcist, exorcism, conjuring, insidious, annabelle, chucky, "evil dead", saw,
hostel, "human centipede", purge, halloween (film), "texas chainsaw", slasher,
zombie (outside Kids whitelist), demon, devil possession
Title keywords AR: رعب, مرعب, دموي, مذبحة, مسلخ, زومبي, عفريت, جن, شيطان,
لعنة, مسكون, المقبرة (في سياق الرعب)
Violence keywords EN: war (in Kids), killer, assassin, hitman, mafia, cartel,
gangster, revenge kill, snuff, torture
AR: قاتل, اغتيال, مافيا, عصابات, انتقام دموي

## 3. Block ENTIRELY — LGBT / "شذوذ" themes
Title/description keywords EN: gay, lesbian, lgbt, lgbtq, queer, transgender,
bisexual, pride (in that context), "coming out", same-sex
AR: شذوذ, مثلي, مثلية, سحاق, متحول جنسيا, فخر المثليين
Note (honest limit): this theme is often NOT in the title — it hides in
descriptions/ratings. The strong guard is the Kids whitelist (section 5) plus
blocking TV-MA / unrated drama for the kids' rows.

## 4. Block ENTIRELY — profanity / vice promotion
Keywords EN: explicit, uncensored, unrated, "sex comedy", stoner, "drug",
cannabis, weed (in titles), casino/gambling groups for kids
AR: خمر, مخدرات, حشيش, قمار, رهان (groups), ألفاظ خارجة
Ratings rule (all sections): NC-17 and TV-MA are blocked everywhere on the home rows.
Kids rows: nothing above PG / TV-PG.

## 5. Kids section — WHITELIST ONLY (the real guarantee)
Allowed groups only: Kids, Children, Family, Animation, Cartoons, Anime (kids),
Disney, Junior, أطفال, كرتون, رسوم متحركة, عائلي
Plus known kids channels: Spacetoon, MBC3, Jeem TV, Baraem, Cartoon Network,
Boomerang, Nick Jr, Nickelodeon, Disney Channel/Junior, Baby TV, JimJam, Duck TV.
Anything not matching the whitelist simply never appears in the Kids section.

## 6b. Block ENTIRELY — immodesty / عري, esp. music video clips (Mo, 18 Dec 2026, voice call)
Mo's words: any women naked/immodest, swimwear, nakedness — block; "غالبًا دي
بتبقى فيديو كليبس الأغاني" (it is mostly the song video clips).
- REFINED by Mo (21:02): ordinary song clips are FINE — do NOT exclude the
  music-clip category as a whole. Block a clip when its metadata marks it as
  dancing + immodesty: dance keywords EN: dance, dancing, belly dance,
  bellydance, twerk, رقص, راقصة, رقص شرقي, هز وسط — combined with, or on
  channels/groups dedicated to, dance clips (a channel whose whole output is
  رقص/immodest clips is blocked as a group).
  (Audio songs/radio are unaffected; this is about video clips.)
- Title keywords EN: bikini, swimwear, swimsuit, beach party, pool party,
  sexy, hot girls, nude, naked, lingerie, "music video" + any section-1 word.
- Title keywords AR: مايوه, مايوهات, بكيني, عري, عريانة, عارية, نسوان,
  إغراء, اغراء, كليب ساخن, على البحر, شاطئ (في سياق الكليبات).
- SONGS rule (Mo, 21:02): songs must be purposeful/meaningful (هادفة، عن حاجة
  مفيدة). NOT wanted: love songs, insult/profanity songs, المرقعة
  (mahraganat-style rowdy songs), rudeness (قلة الأدب).
  Practice on the home rows: music is whitelist-leaning — preferred groups:
  أناشيد, إنشاد ديني, وطنيات, أغاني تعليمية, أغاني أطفال هادفة.
  Blocked groups/keywords: مهرجانات, مهرجان, شعبي مرقع, love/romance in
  titles (حب, غرام, عشق, حبيبي, وحشتيني, سهرانة, love, romantic, romance),
  profanity in titles (section 4 list), mahraganat artist names as title
  keywords (حمو بيكا, حسن شاكوش, عمر كمال, كزبرة, عنبة).
  Honest limit: a love song with a neutral title can slip past metadata;
  the whitelist-leaning music rows are the strong side of this rule.
- INTIMACY rule (Mo, 21:05, with photos of the TV's music rows as examples —
  Shakira "Dai Dai" Vevo clip, "Hits of 2026" YouTube Music playlist cover):
  no kissing, no hugging/embracing, no قلة أدب in any video or song —
  «ولا بوس ولا أحضان». Keywords EN: kiss, kissing, hug, embrace, romantic,
  love story, couple. AR: بوس, بوسة, أحضان, حضن, قبلة, رومانسي, غرام.
  Practical route for the rows in his photos (YouTube Music / Vevo music
  rows inside SmartTube): hide the Music section/rows in SmartTube
  settings + Restricted Mode ON, so those rows never surface at all.
- YouTube / SmartTube: Restricted Mode ON; no music-video rows on the home
  feed; kids stay on YouTube Kids only.
- Honest limit: on open platforms a clip with a clean title can slip past
  metadata filters; on the curated home rows the category block is total.

## 6. YouTube Shorts
Stock YouTube TV app cannot hide Shorts. Route: SmartTube (installed on the TV)
with Shorts hidden in its settings; kids use YouTube Kids (no Shorts feed).

## 7. POSITIVE recommendations (Mo, 18 Dec 2026, voice call)
Recommendations should always lean to: purposeful content (هادف), educational
content (تعليمي), and respectful comedy (كوميدي محترم).
- Afnon home rows (fully ours): curated rows — تعليمي وعلوم, وثائقيات وطبيعة,
  قرآن ودروس, أناشيد هادفة, كوميدي محترم عائلي, أطفال تعليمي.
- YouTube / SmartTube: cannot rewrite YouTube's algorithm; steer it —
  subscribe/like only approved channels, "Not interested" on bad rows,
  Restricted Mode ON, generic music rows hidden (section 6b).

## 8. Kids' anime + the audit loop (Mo, 18 Dec 2026, voice call)
- Kids' anime/cartoons are NOT automatically safe: only whitelisted kids
  channels/series (section 5), and every anime title still passes the same
  filters — no immodesty, no intimacy, none of the blocked categories.
- AUDIT LOOP (standing arrangement): Mo audits the TV himself from time to
  time. When he finds something that slipped through and asks why it
  appeared, عبدو must explain the cause (which surface, which rule gap)
  and say exactly how it will be blocked or fixed — then apply the fix to
  this blocklist and the relevant settings.

## 9. Alcohol & drugs (Mo, 18 Dec 2026, 21:29 — «امنع اي سكر ومخدرات»)
Anything centred on or promoting alcohol or drugs is blocked entirely —
channels, groups, playlists and titles.
- Group/channel names: bar, pub, brewery, winery, خمور, كحوليات, حانات.
- Title keywords EN: alcohol, beer, wine, vodka, whisky, whiskey, cocktail,
  drunk, cannabis, marijuana, weed, cocaine, meth, heroin, drugs, stoner.
- Title keywords AR: خمر, خمور, كحول, بيرة, نبيذ, ويسكي, فودكا, مخدرات,
  حشيش, بانجو, ترامادول, كوكايين, هيروين, مخدر, سكر (بمعنى الثمالة).
- Same metadata limit as the other categories: a clean-titled item can
  slip; the kids whitelist (section 5) is unaffected and stays the
  guarantee for the children.

## Honest limits
Filters read names, groups and ratings from the provider's metadata. A wrongly
labelled title can slip past a blacklist — that is why Kids is whitelist-only and
the adults' rows still drop whole groups before titles are even checked.

## Implementation status — SmartTube (19 Dec 2026, 00:34, verified on-device)
Mo found on 19 Dec that SmartTube had NEVER been configured (Shorts running, sections open) and challenged عبدو — correctly. Applied live via ADB UI navigation and verified by screencap:
- Settings → General → Set-up sections: **Shorts ☐ OFF, Music ☐ OFF** (sidebar verified after: Home, Kids, Sports, LIVE, Gaming, News, Channels, Subscriptions, History — no Shorts, no Music).
- Settings → General → Hide content: **"Hide shorts everywhere" ☑ ON** (auto-enabled all sub-hides: Home, search, Subscriptions, channel, History, Trending — all ☑).
- Searched General / Player / User interface / Misc / Hide content: **SmartTube 32.99 has NO global "Restricted Mode" toggle.** Available levers: Child mode (Misc — blocks search + suggestions, password-protects settings; needs Mo to choose the password — NOT enabled), per-channel blocking (context menu / Blocked Channels section).
- SmartTube's "Kids" sidebar section is YouTube's kids CATEGORY feed, not YouTube Kids — unsuitable items can still surface there (Mo saw a Music/dance row inside it). Real kids surface = YouTube Kids app (install still pending) + Afnon whitelist rows.

---
**تصحيح صريح — 19 Dec 2026, 00:38 (بطلب مو المباشر):**
مو سأل: الكلمات والقنوات دي اتحجبت فين؟ الإجابة الصادقة: **في ولا حتة.**
- القايمة دي خطة مكتوبة في الملف ده بس، وكان المفروض تتنفذ جوه Afnon عند بناء صفوف المحتوى من الـ playlist — والميزة دي لسه ما اتبنتش.
- SmartTube/YouTube نفسه ما عندوش خاصية حجب بالكلمات خالص، وحجب القنوات فيه قناة-قناة يدويًا بس.
- UXP Parental Control اتفتح لأول مرة 19 Dec 00:37: بيطلب إنشاء PIN جديد (يعني عمره ما اتظبط)، وخرجت بـ Cancel من غير ما أحط أي رقم — الـ PIN قرار مو وحده.
- اللي اتنفذ فعلًا لحد دلوقتي: SmartTube sections (Shorts/Music OFF) + Hide shorts everywhere ON — بالصور st-18/st-25.
