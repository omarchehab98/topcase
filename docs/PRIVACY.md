# Privacy

Topcase needs a powerful permission to work, so here is exactly what it does with it. Everything below can be checked in the
code, and the sentence that matters most is enforced by Android: **Topcase has no internet permission, so it can't send
anything anywhere.** Nor does it hand what you say to anything that can.

Topcase says the short version of this before you turn it on, and does nothing until you agree. It looks at the screen only while
it is open on the phone.

## What it can see, and why

| Access | Used for | Not used for |
|---|---|---|
| Accessibility: see windows and what is on them | Finding the text field you clicked, the window the Dock should move, the apps that are open, and the page that keys or reader mode scroll | Reading along. Nothing on the screen is ever written down |
| Accessibility: gestures and keys | Clicking, scrolling and typing on the monitor, when you do it on the phone | Acting by itself |
| Microphone, asked for on first use | Dictation, while the microphone button shows Stop. It ends by itself after a minute without a word | Listening at any other time |
| Whether a keyboard or a mouse is connected | Showing what helps beside it | Anything else. Which one it is isn't looked at |
| The list of installed apps that have an icon | The Dock and Applications | Anything else |

## What it keeps

| What | Where | Until |
|---|---|---|
| Dock and settings | The app's private storage, left out of backups | You uninstall |
| How often you open each app from Topcase, and for what kind of thing you searched, e.g. mail. Never what you typed | The same | It fades by half each month, and goes with the app when you uninstall that |
| Text you copied with Topcase, whatever was copied last when you open its clipboard or while that is open, and what you type or say before choosing a text field | Memory only: the last 20 texts, up to 20 MB together. Password fields are skipped | Topcase stops |
| A trace of use, **off unless you turn it on** | The app's private storage | You delete it in the menu |

A trace holds where your fingers went on the trackpad and what Topcase made of it, down to how wide a window got when you pressed its button. It holds nothing from the screen: no text,
no apps, no windows. It leaves the phone only if you press Share logs. (Before 1.4 it also held which apps were open. Delete logs
in the menu removes those.)

## What others do

- **Dictation** is done by Android's speech recognizer that works on the phone. Topcase never uses the one that needs the internet;
  where the phone can't do it alone, there is no dictation. Android may fetch the speech model for your language.
- **Links** in the menu open in your browser.

## Permissions it doesn't ask for

Internet, storage, contacts, location, notifications, drawing over other apps, or root.

If something here isn't true, that is a bug: [report it](https://github.com/omarchehab98/topcase/issues), without recordings
or screenshots that show anything private.
