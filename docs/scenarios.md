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
Reddit has a 60-second wait and up to 6 opens a day. Each time you open it, you wait 60 seconds, then it opens. If you leave and come back within 1 minute, it doesn't count as a new open, so you don't wait again. If you leave during the wait, you weren't in the app yet, so the wait starts over. The 7th open of the day is blocked.

## 8. Break reminder
Instagram has a break reminder every 20 minutes. After 20 minutes you get a nudge. After 40 minutes you get another.

## 9. Updates
You have version 0.1.0, and version 0.1.1 is on GitHub. ControlMe offers the update. If the repo is private or GitHub can't be reached, ControlMe says "Can't check for updates right now. Try again later." and keeps working.

## 10. First setup
You install ControlMe at 9:00 AM on Monday. The walkthrough sorts Instagram and Reddit into Social, Messages into "Messages and calls," and Maps into "Maps." Messages and Maps are essential. You choose a 1-hour wait for looser changes. Everything you set during the walkthrough starts right away. At 8:00 PM you raise Social's limit to 1h 30m. It starts right away, because the 24-hour grace period is still on. At 9:30 AM on Tuesday the grace period is over. You raise Social's limit to 2h, and the change waits until 10:30 AM.

## 11. Shared Social limit
Instagram and Reddit are in Social, which has a shared 1-hour limit. You use Instagram for 40 minutes, then Reddit. After 20 minutes on Reddit, ControlMe blocks it and says "You've used your 1h on Social." Instagram is blocked too. Chrome still opens.

## 12. Each app gets its own limit
2 games are in Games, set to 30 minutes for each app. After 30 minutes, ControlMe blocks the first game. The second game still opens and has its own 30 minutes.

## 13. Start over
You finish setup at 9:00 AM on Monday, with a 1-hour wait for looser changes. At noon you tap "Reset and start setup again." It happens right away, because the grace period is still on, and setup opens again. You set up again. On Tuesday at 1:00 PM you use Instagram for 20 minutes, then tap reset again. Now the grace period is over, so the reset waits until 2:20 PM. Then your rules are gone and setup opens. Today's 20 minutes still count, so a reset can't give you fresh time.

## 14. New app
Games has a 30-minute limit. On Friday at 7:00 PM you install a new game. ControlMe sends a notification: "You installed it. Tap to put it in a group." The Today screen shows "1 new app to sort." You tap Sort now and put the game in Games. It starts right away, because a group with a limit is stricter. The game leaves the list and has the 30-minute limit.


## 15. Match my pace
Your daily total starts at 3h, and your plan matches your pace down to 1h. In week 1 you use 2h 30m on 5 days and 2h 55m on 2 days. So week 2's limit is 2h 30m, the time you stayed within on 5 of the 7 days. In week 2 you use almost all of it every day, so week 3's limit drops by the smallest step, to 2h 25m. In week 3 you use only 30 minutes a day. One light week can't cut your limit by more than 20%, so week 4's limit is 1h 56m.

## 16. Trends
Your daily total is 3h. You install ControlMe on a Sunday. The next week you use YouTube for 1h 30m and Reddit for 30 minutes each day. On that Sunday you lower your total to 2h 30m. The week after, you use YouTube for 1h a day and Reddit for 30 minutes. On Monday, Trends shows an average of 1h 30m a day, down 30m from the week before. YouTube is the only app listed as changed. The chart still shows the 3h limit on the older days. Your first Sunday isn't in the averages, because it may be a partial day.

## 17. Parts of apps
You block Spotlight. At 6:00 PM you open Snapchat, and it works as usual. When you open Spotlight, ControlMe closes it. Stories still play, because you didn't include them. You take the block off, but that change waits. You earn an override for 10 minutes. Spotlight opens, and ControlMe closes it again at 6:15 PM.

## 18. One limit for every feed
You set 20 minutes a day for all feeds together, and allow videos people send you. At noon you watch Shorts for 12 minutes, then open Reels. After 8 more minutes, ControlMe closes Reels. Instagram stays open, and a Reel your friend sent you still plays. The next morning, Reels opens again.

## 19. Time per interval
You allow 5 minutes of Shorts in every hour, and none from 10:00 PM to 7:00 AM. You start watching at 8:00 PM. After 5 minutes, ControlMe closes Shorts and says it opens again at 9:00 PM. At 9:00 PM it opens. At 10:00 PM it's closed until 7:00 AM.

## 20. Links from a reader
Your RSS reader has a 30-minute limit, and Firefox has a 15-minute limit. You read for 10 minutes, tap a link, and read it in Firefox for 10 minutes. Then you go back to the reader for 5 minutes. All 25 minutes count on the reader, and none on Firefox. You open another link, and after 5 minutes ControlMe says you've used your 30 minutes on the reader. You go home and open Firefox. It opens, and its own 15 minutes start.

## 21. File picker
Your daily total is 30 minutes, and Notes is essential. YouTube uses up the total. You open Notes and tap to add a file. Android's file picker opens, even though your total is used up. The 2 minutes you spend there count on Notes.

## 22. Two banks
You get 1 app override and 2 rule overrides a week. On Monday you use your app override on YouTube. When the time is up, ControlMe blocks YouTube again, and you have no app overrides left. You raise YouTube's limit and use a rule override to start the change now. You have 1 rule override left. Next Monday, both banks are full again.

## 23. New app grace
On Friday at 7:00 PM you install Notes and give it a 10-minute limit. On Saturday at 6:00 PM you make it essential. That starts right away, because Notes is new. You also raise YouTube's limit, but that waits, because YouTube isn't new. At 7:00 PM the 24 hours are over, and looser changes to Notes wait too.

## 24. Swiping a block away
YouTube has a 30-minute limit, and you use it up. ControlMe blocks YouTube. You swipe the block away and go back to YouTube. ControlMe blocks it again within a second, every time, until you leave YouTube.

## 25. Typing past a limit
Reddit has a 30-minute limit. After 25 minutes, you tap a text box and the keyboard opens. The clock keeps running while you type. 5 minutes later, ControlMe blocks Reddit, even though the keyboard is still open.

## 26. An essential planner
Your daily total is 1 hour, and your planner is essential. You use the planner for 40 minutes. ControlMe counts that time, but it doesn't send break reminders. Maps is Not counted, so 30 minutes in Maps adds nothing. After 20 minutes on YouTube, your total is used up and ControlMe blocks YouTube. The planner still opens, and its time still counts. 10 minutes later, Today and the widgets show "10m over" in red.

## 27. A home screen you installed
You use a home screen app from the Play Store, and Tailscale. ControlMe sees what they do, and treats them as system apps. They always work and never count, even during lockdown. Firefox and YouTube still follow your rules, even if they came with your phone.

## 28. An emergency
At 3:30 PM on Monday, YouTube's limit runs out. You need it, so you start an emergency from the block screen. YouTube opens again, and every other limit is off for 24 hours. At 11:00 PM Reddit opens, even though sleep lockdown is on. ControlMe still guards its own Settings page. Your 60 minutes on YouTube are recorded, but they don't count. On Tuesday the emergency is over. You can't start another one until you spend an app override to get it back.

## 29. Reddit's app and website share one limit
You put the Reddit app and reddit.com in one group with a 30-minute limit. You use the app for 20 minutes, then open old.reddit.com in Chrome. After 10 minutes there, ControlMe covers the page. Chrome stays open, and other websites still work. The Reddit app is blocked too. Your daily total counts each minute once.

## 30. A blocked category with one website you allow
You block social media websites. ControlMe covers instagram.com and linkedin.com. You need LinkedIn, so you add it to the websites to allow. That makes your rules looser, so it starts after 24 hours. Then LinkedIn opens, and Instagram stays covered.

## 31. Changing the phone's clock
On Monday at 9:00 AM you allow Reddit again, and the change waits 24 hours. At noon you use YouTube for 20 minutes, then set the clock back an hour. ControlMe keeps counting, and blocks YouTube after 10 more minutes. You set the clock 2 days ahead, and then pick a time zone where it's already Tuesday. YouTube and Reddit stay blocked. On the real Tuesday, YouTube opens again. Reddit opens at 9:00 AM.

## 32. Changing the clock during sleep lockdown, or to get overrides back
You spend your only app override for the week. Setting the clock a week ahead doesn't give you a new one. At 11:00 PM you set the clock to the next morning. Sleep lockdown stays on.

## 33. Changing a rule twice while it waits
YouTube has a 1-hour limit. On Monday at 9:00 AM you raise it to 2 hours. The screen shows 2 hours right away, and says that 1 hour applies until Tuesday at 9:00 AM. At noon you add a 30-second wait. That's stricter, so it starts right away, and the 2-hour limit still starts on Tuesday at 9:00 AM. If you cancel instead, the screen shows 1 hour again, and the 30-second wait stays.
