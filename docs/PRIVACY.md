# Privacy

Topcase needs a powerful permission to work, so here is exactly what it does with it. Everything below can be checked in the
code, and the sentence that matters most is enforced by Android: **Topcase has no internet permission, so it can't send
anything anywhere.** The two things it hands to other apps, because you ask, are under [What others do](#what-others-do).

## What it can see, and why

| Access | Used for | Not used for |
|---|---|---|
| Accessibility: see windows and what is on them | Finding the text field you clicked, the window the Dock should move, and the apps that are open | Reading along. Nothing on the screen is written down, unless you turn on Record usage (below) |
| Accessibility: gestures and keys | Clicking, scrolling and typing on the monitor, when you do it on the phone | Acting by itself |
| Microphone, asked for on first use | Dictation, while the microphone button is lit | Listening at any other time |
| The list of installed apps that have an icon | The Dock and Applications | Anything else |

## What it keeps

| What | Where | Until |
|---|---|---|
| Dock and settings | The app's private storage, left out of backups | You uninstall |
| Text you copied with Topcase, and words waiting for a text field | Memory only. Password fields are skipped | Topcase stops |
| Usage recording, **off unless you turn it on** | The app's private storage | You delete it in the menu |

A usage recording holds finger positions, what Topcase did with them, the place and type of buttons on the monitor, and which
apps were open there. It never holds text: nothing typed, spoken, copied or shown. It leaves the phone only if you press
Share logs, so look at it as a list of the apps you used before you send it to anyone.

## What others do

- **Dictation** is done by Android's speech service. Topcase asks for the one that works on the phone. Where the phone
  has none for your language, the usual one is used, and that may use the network under its own privacy policy.
- **Links** in the menu open in your browser.

## Permissions it doesn't ask for

Internet, storage, contacts, location, notifications, drawing over other apps, or root.

If something here isn't true, that is a bug: [report it](https://github.com/omarchehab98/topcase/issues), without recordings
or screenshots that show anything private.
