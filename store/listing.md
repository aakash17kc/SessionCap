# Play Console copy

## App details

- **App name:** SessionCap
- **Category:** Productivity
- **Tags:** Digital wellbeing, Productivity
- **Contains ads:** No
- **Price:** Free

**Short description (80 max):**

> Cap app use per session, not just per day. Cooldowns that actually stick.

**Full description:**

> Daily limits are easy to blow through in one long scroll. SessionCap also limits each sitting.
>
> Set three things per app:
> • Daily limit: total time per day (e.g. 2 hours)
> • Session limit: continuous use before the app closes (e.g. 15 minutes)
> • Cooldown: how long before you can start the next session (e.g. 1 hour)
>
> When a session runs out, SessionCap sends you to the home screen. Open the app again during the cooldown and you'll see a calm "back at 9:45 PM" screen instead.
>
> • Grace period: step out to reply to a message and come back, and your session continues
> • Quiet heads-up 5 minutes before a session ends
> • Need a moment? Take 5 more minutes after a 10-second pause
> • Daily limits reset at midnight
>
> Built to be light on battery: SessionCap does nothing while your screen is off, and uses exact timers instead of constant checking while it's on.
>
> Private by design: no internet permission, no accounts, no ads, no analytics. Your usage data never leaves your phone.
>
> SessionCap uses Usage Access to see which app is open, and "Display over other apps" to show the limit screen.

## Graphics

- App icon: `store/icon-512.png`
- Feature graphic: `store/feature-graphic.jpg`
- Phone screenshots: `store/screenshots/*.png`

## App content forms

**Privacy policy URL:** https://aakash17kc.github.io/SessionCap/privacy-policy.html

**App access:** All functionality is available without special access (no login).

**Ads:** No ads.

**Content rating questionnaire:** Category "Utility, Productivity, Communication, or Other"; answer No to every content question. Expected rating: Everyone / 3+.

**Target audience:** 18 and over (keeps the app out of the Families policy).

**Data safety:**
- Does your app collect or share any of the required user data types? **No**
- (No data leaves the device, so nothing is "collected" under Play's definition.)

**Government apps / Financial features / Health:** No / None / No.

## Foreground service declaration (Special use)

- **Permission:** `FOREGROUND_SERVICE_SPECIAL_USE`
- **Description:**

> SessionCap is a digital wellbeing app. Its foreground service enforces time limits the user sets for specific apps: a daily limit, a per-session limit and a cooldown. The service must keep running while the screen is on to detect when a limited app comes to the foreground and to close it at the exact moment its session ends. It stops all work while the screen is off and shows a minimal persistent notification. None of the other foreground service types fit: this is not media, location, data sync, health tracking or a call.

- **User impact if deferred or interrupted:** Limits would not be enforced; the user could keep using an app past the limit they chose.
- **Video:** upload `store/fgs-demo.mp4` to YouTube as **Unlisted** and paste the link.
