<p align="center">
  <img src="docs/screenshots/banner.webp" alt="MoneyLog screens" width="100%">
</p>

<h1 align="center">MoneyLog</h1>

<p align="center">
  <b>Your money, logged by itself from your bank SMS. Offline, private, free.</b><br>
  Budgets · saving target · groceries · Zakat · wealth & net worth · bills · trips · loans
</p>

<p align="center">
  <a href="https://github.com/moh-sd2/MoneyLog/releases/latest"><img alt="Download the latest version" src="https://img.shields.io/github/v/release/moh-sd2/MoneyLog?label=Download&style=for-the-badge&color=0CA678"></a>
  <a href="https://ko-fi.com/moh93"><img alt="Buy me a coffee on Ko-fi" src="https://img.shields.io/badge/Ko--fi-Buy%20me%20a%20coffee-C2410C?style=for-the-badge&logo=ko-fi&logoColor=white"></a>
</p>

<p align="center">Android 8 or newer · English and العربية · no account · <b>no internet permission at all</b></p>

---

## Why MoneyLog

Most budgeting apps want you to type every payment, or to link your bank account to their servers. MoneyLog does neither. Your bank already texts you every time you pay. MoneyLog reads those messages **on your phone**, files each payment under a category, and learns the shops you use. Nothing is uploaded, because the app has no permission to use the internet.

## What it does

| | |
|---|---|
| **Logs payments by itself** | Reads bank SMS as they arrive, even with the app closed. Works with CBQ, QIB and Dukhan Bank out of the box, and learns other banks' messages after you fill one in. |
| **Sorts quickly** | Shops it knows go straight in. New ones wait in *To sort*, with Quick sort, Accept suggestions, Group by shop and Select many. |
| **Home & stats** | Saving against your target, spending by category, budgets, a calendar of every day's spending, and month-to-month charts. |
| **Monthly summary** | On the 1st: what you saved, what changed, and what's coming next month. |
| **Groceries** | A tap-to-need shopping list, plus a price-per-unit compare. |
| **Zakat Tracker** | Hijri Hawl, nisab check with your gold price, 2.5% due, earlier Hawls and any balance still owed, and a log of everyone you paid. |
| **Current wealth & net worth** | Bank accounts, deposits with interest and maturity, gold (price log and gain or loss), cash in hand, minus what you owe. |
| **Power & water** | Electricity, water and cooling bills and use, combined or split, with your summer peaks. |
| **More trackers** | Upcoming payments, trips, people & loans, loyalty points (beta), cash wallet, achievements. |
| **Private** | App lock (PIN or fingerprint), an app icon that can look like a calculator or notes app, and weekly automatic backups to a folder you choose. |

## Screens

<p align="center">
  <img src="docs/screenshots/home.webp" width="23%" alt="Home">
  <img src="docs/screenshots/quick-sort.webp" width="23%" alt="Quick sort">
  <img src="docs/screenshots/stats.webp" width="23%" alt="Stats">
  <img src="docs/screenshots/calendar.webp" width="23%" alt="Calendar">
</p>
<p align="center">
  <img src="docs/screenshots/zakat.webp" width="23%" alt="Zakat">
  <img src="docs/screenshots/wealth.webp" width="23%" alt="Current wealth">
  <img src="docs/screenshots/power-water.webp" width="23%" alt="Power and water">
  <img src="docs/screenshots/groceries.webp" width="23%" alt="Groceries">
</p>

<sub>The screens show made-up demo data.</sub>

## Install

1. On your phone, open **[the latest release](https://github.com/moh-sd2/MoneyLog/releases/latest)** and download `MoneyLog-x.y.apk` (under *Assets*).
2. Open the downloaded file. If Android asks, allow your browser or Files app to **install unknown apps**, then tap **Install**.
3. If **Play Protect** warns you, tap *More details › Install anyway*. It warns about any app that reads SMS and doesn't come from the Play Store.
4. Open MoneyLog and follow the welcome screen. To read bank SMS, Android may show the permission as a **restricted setting**. In that case: *Settings › Apps › MoneyLog › ⋮ (top right) › Allow restricted settings*, then allow SMS in MoneyLog.

**Updating:** download the new APK and open it. It installs over the old one and **keeps all your data**. In the app: *Settings › Help & about › Check for updates*.

**Don't want it to read SMS?** Choose *Not now* on the welcome screen. Zakat, wealth, groceries and adding payments by hand all work without it.

## Your data and privacy

- The app has **no internet permission**, so it cannot send anything anywhere. It doesn't use analytics, ads or an account.
- It only reads SMS from the bank conversations you pick, and only to find payments.
- Everything is stored inside the app on your phone. Back it up from *Settings › Back up, export & restore*, or turn on the weekly backup.

Read the full **[privacy policy](PRIVACY.md)**.

## Help add your bank

MoneyLog understands CBQ, QIB and Dukhan Bank messages and can learn others. To have your bank work out of the box, open an issue with **[New bank format](https://github.com/moh-sd2/MoneyLog/issues/new?template=new_bank.md)** and paste 2 or 3 example messages, **with your card number, balance and name removed**.

## Support

MoneyLog is free and made by one person in his spare time. If it helps you, you can **[buy me a coffee on Ko-fi](https://ko-fi.com/moh93)** ☕

Found a bug? **[Report it here](https://github.com/moh-sd2/MoneyLog/issues/new?template=bug_report.md)**.

## Source code

The source is here so you can see exactly what the app does with your messages. Build instructions are in [BUILD.md](BUILD.md).

**All rights reserved.** You're welcome to read the code and build it for your own use. You may not publish it, sell it, or reuse it in other apps without written permission. See [LICENSE](LICENSE).

---

<div dir="rtl">

## بالعربية

**MoneyLog** يسجّل مصروفك تلقائياً من رسائل البنك على هاتفك، دون إنترنت ودون حساب. فيه الميزانيات وهدف الادخار والبقالة و**متتبع الزكاة** بالحول الهجري والنصاب، والثروة الحالية وصافي الثروة، وفواتير الكهرباء والماء، والرحلات والقروض.

نزّل أحدث إصدار من **[صفحة الإصدارات](https://github.com/moh-sd2/MoneyLog/releases/latest)**، وافتح ملف `MoneyLog-x.y.apk` لتثبيته. التحديث يُثبَّت فوق القديم ويحتفظ بكل بياناتك.

</div>
