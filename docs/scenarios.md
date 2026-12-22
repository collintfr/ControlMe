# User stories

Each story here is also a test in `core/src/test/kotlin/app/controlme/core/scenarios/Scenarios.kt`. If you change one, change the other.

## 1. Evening YouTube
You set YouTube to 1 hour a day. At 7:00 PM you start watching. At 8:00 PM ControlMe blocks it and says it opens again at 12:00 AM. You have 3 overrides this week. You choose the slider challenge, miss once, then hit all 5 numbers. You pick 20 minutes. ControlMe opens YouTube. After 20 minutes it blocks YouTube again, and you have 2 overrides left.

## 2. Midnight scroll
Sleep lockdown runs from 10:00 PM to 6:00 AM, and Messages is essential. At 9:30 PM you get a reminder that lockdown starts soon. At 10:00 PM ControlMe closes Chrome. At 11:00 PM you try Reddit, and it's blocked until 6:00 AM. Messages still opens. You write a 150-word reason and end lockdown for 30 minutes. Reddit opens, and after 30 minutes lockdown comes back.

## 3. Weak moment
At 9:00 PM on Monday you try to raise YouTube's limit from 1 hour to 1.5 hours. ControlMe waits 24 hours: the change starts at 9:00 PM on Tuesday, not before. You open ControlMe's page in Android Settings, and ControlMe covers it with the guard. Later you lower the limit to 30 minutes. That change starts right away, because it's stricter.

## 4. Installed TikTok
TikTok is banned. You install it anyway. ControlMe asks you to uninstall it. Each time you open TikTok, ControlMe blocks it with no override option. Its Play Store page is blocked too.

## 5. Step-down month
Your daily total starts at 3h 05m and drops 10% each Monday, down to 1h 30m. If you go over on 3 or more days in a week, the next step is skipped. Week 1 goes well, so week 2's limit is 2h 47m. In week 2 you go over on 3 days, using overrides. So week 3's limit stays at 2h 47m. Week 4 drops to 2h 30m, and the next step is 2h 15m.

## 6. Daily total reached
Your daily total is 2h 30m. Maps doesn't count, and Messages is essential. You use Maps for 20 minutes, then YouTube until your total runs out. ControlMe blocks YouTube and Reddit, because both count. Maps and Messages still open.

## 7. Breather and opens
Reddit has a 60-second wait and up to 6 opens a day. Each time you open it, you wait 60 seconds, then it opens. If you leave and come back within 15 seconds, it doesn't count as a new open. The 7th open of the day is blocked.

## 8. Break reminder
Instagram has a break reminder every 20 minutes. After 20 minutes you get a nudge. After 40 minutes you get another.

## 9. Updates
You have version 0.1.0, and version 0.1.1 is on GitHub. ControlMe offers the update. If the repo is private or GitHub can't be reached, ControlMe says "Can't check for updates right now. Try again later." and keeps working.
