package com.omarchehab.topcase.core

/**
 * What people use apps for, in the words they would type.
 *  - [words] are typed for it, and also give away an app that has one in its name or package.
 *  - [asked] are only typed: on an app they would say too little.
 *  - [brands] are names known around the world, only where Android can't tell: it has no notion of a bank or a
 *    taxi, and such names rarely say it. An app missing here is still found by name, and by what else it says.
 */
class AppPurpose(val key: String, words: String, asked: String = "", brands: String = "") {
    val words = list(words)
    val asked = this.words + list(asked)
    val brands = list(brands).toSet()

    private fun list(s: String) = s.split(", ").filter { it.isNotEmpty() }

    companion object {
        // Android can tell these, see AppFacts.
        const val ASSISTANT = "assistant"
        const val BOOK = "book"
        const val BROWSER = "browser"
        const val CALCULATOR = "calculator"
        const val CALENDAR = "calendar"
        const val CALL = "call"
        const val CAMERA = "camera"
        const val CLOCK = "clock"
        const val CODES = "codes"
        const val CONTACTS = "contacts"
        const val DOCUMENT = "document"
        const val FILES = "files"
        const val FITNESS = "fitness"
        const val GAME = "game"
        const val MAIL = "mail"
        const val MAP = "map"
        const val MESSAGE = "message"
        const val MUSIC = "music"
        const val NEWS = "news"
        const val NOTES = "notes"
        const val PASSWORD = "password"
        const val PAY = "pay"
        const val PHOTO = "photo"
        const val RECORD = "record"
        const val SETTINGS = "settings"
        const val SMART_HOME = "smart home"
        const val SOCIAL = "social"
        const val STORE = "store"
        const val TERMINAL = "terminal"
        const val TRANSLATE = "translate"
        const val VIDEO = "video"
        const val VPN = "vpn"
        const val WEATHER = "weather"

        val all = listOf(
            AppPurpose(ASSISTANT, "ai, assistant, chatbot, gpt, copilot", "artificial intelligence, llm, bot, ask", "chatgpt, claude, gemini, perplexity, deepseek, grok, mistral"),
            AppPurpose(BOOK, "book, ebook, reader, audiobook, library", "read, novel, epub", "kindle, audible, kobo"),
            AppPurpose(BROWSER, "browser", "web, internet, website, www, surf"),
            AppPurpose(CALCULATOR, "calculator, calc", "math, sum, calculate"),
            AppPurpose(CALENDAR, "calendar, agenda, planner", "schedule, event, appointment, date"),
            AppPurpose(CALL, "phone, dialer, call, voip", "telephone, dial, ring"),
            AppPurpose(CAMERA, "camera", "selfie, take photo, take picture"),
            AppPurpose(CLOCK, "clock, alarm, timer, stopwatch", "time, wake up, countdown"),
            AppPurpose(CODES, "authenticator, 2fa, otp, totp, mfa, two factor", "two step, verification, verify, login code, code, token, security", "authy, duo, okta"),
            AppPurpose(CONTACTS, "contact, address book", "people"),
            AppPurpose(DOCUMENT, "document, doc, office, word, pdf", "write, letter, essay"),
            AppPurpose(FILES, "file, storage, cloud, drive, backup, sync, documents", "folder, download", "dropbox, onedrive, mega"),
            AppPurpose(FITNESS, "fitness, workout, gym, exercise, running", "steps, sport, training", "strava, fitbit, garmin"),
            AppPurpose(GAME, "game, chess, puzzle, sudoku, solitaire", "play"),
            AppPurpose(MAIL, "mail, email", "inbox, e mail", "outlook"),
            AppPurpose(MAP, "map, navigation, gps", "directions, route, navigate, traffic, where, transit, bus, train"),
            AppPurpose(MESSAGE, "message, messaging, messenger, sms, chat, texting", "text, dm, mms", "whatsapp, telegram, signal, wechat, viber, discord, kakaotalk, slack"),
            AppPurpose(MUSIC, "music, audio, song, radio, podcast, mp3", "listen, album, playlist, sound"),
            AppPurpose(NEWS, "news, newspaper, magazine", "headlines, articles"),
            AppPurpose(NOTES, "note, notebook, memo, journal", "write, list, todo, to do, ideas", "evernote, notion, obsidian, joplin"),
            AppPurpose(PASSWORD, "password, passkey, vault, keepass", "login, credentials, secrets"),
            AppPurpose(PAY, "pay, payment, wallet, cash, money", "tap to pay, contactless, send money, transfer, split, bill", "paypal, venmo, zelle, wise, transferwise, splitwise, alipay, klarna, swish, revolut"),
            AppPurpose(PHOTO, "photo, gallery, picture, image, album", "pics, pictures"),
            AppPurpose(RECORD, "recorder, voice memo, dictaphone", "record, audio recording, transcribe, dictate"),
            AppPurpose(SETTINGS, "settings", "wifi, bluetooth, preferences, configuration, options, brightness, battery, network, notifications"),
            AppPurpose(SMART_HOME, "smart home, iot, thermostat", "light, lamp, bulb, plug, switch, house, devices", "kasa, hue, tuya, smartthings, alexa, nest"),
            AppPurpose(SOCIAL, "social", "feed, post, friends, tweet", "facebook, instagram, twitter, tiktok, snapchat, reddit, linkedin, threads, bluesky, mastodon, pinterest"),
            AppPurpose(STORE, "app store", "install, download, get apps, update"),
            AppPurpose(TERMINAL, "terminal, shell, ssh, console", "command line, linux, bash", "termux, connectbot"),
            AppPurpose(TRANSLATE, "translate, translator, dictionary", "language, translation", "deepl"),
            AppPurpose(VIDEO, "video, movie, tv, film, cinema", "watch, stream, streaming, show, series, clip", "youtube, netflix, hulu, disney, twitch, vimeo, plex, tiktok"),
            AppPurpose(VPN, "vpn, firewall, proxy", "private network, tunnel"),
            AppPurpose(WEATHER, "weather, forecast, meteo", "rain, temperature, sun, snow"),

            // It can't tell these.
            AppPurpose("access", "door, key, lock, access, keyless, intercom", "unlock, entry, gate, building"),
            AppPurpose("bank", "bank, banking, credit card, credit union", "money, finance, account, credit, card, balance, deposit, check", "chase, bofa, citi, amex, americanexpress, hsbc, barclays, santander, bbva, ing, revolut, monzo, n26, capitalone, wellsfargo, ubs"),
            AppPurpose("code", "git, code, developer", "repository, pull request, programming, dev", "github, gitlab"),
            AppPurpose("draw", "draw, drawing, paint, sketch, design, studio", "art, edit"),
            AppPurpose("find", "find, locate, finder, tracker", "find my phone, find my device, find phone, lost phone, lost, tracking"),
            AppPurpose("food", "food, eat, delivery, restaurant, takeout, recipe", "order, hungry, dinner, lunch, meal, pizza, takeaway", "doordash, ubereats, grubhub, deliveroo, justeat, swiggy, zomato, foodpanda"),
            AppPurpose("health", "health, medical, doctor, hospital, clinic, pharmacy", "medicine, prescription, sick", "mychart"),
            AppPurpose("housing", "resident, apartment, tenant, rent, landlord", "home, lease, maintenance, building", "airbnb, zillow"),
            AppPurpose("insurance", "insurance", "car insurance, claim, policy", "geico, allianz, axa, progressive, statefarm"),
            AppPurpose("invest", "invest, investment, stock, broker, trading", "shares, portfolio, retirement, finance, money, market", "fidelity, schwab, vanguard, robinhood, etrade, etoro, degiro"),
            AppPurpose("meeting", "meeting, meet, video call, conference", "videocall, video chat, webinar, facetime", "zoom, teams, webex, skype"),
            AppPurpose("parcel", "parcel, package, shipment, courier", "tracking, post, delivery, mail", "ups, fedex, usps, dhl"),
            AppPurpose("parking", "parking, park", "garage, meter", "paybyphone, easypark, ringgo, justpark, parkopedia"),
            AppPurpose("phone plan", "carrier, sim", "mobile data, phone plan, roaming, phone bill", "verizon, vodafone, orange, telekom"),
            AppPurpose("religion", "prayer, bible, quran, torah, church", "koran, pray, religion, faith"),
            AppPurpose("ride", "taxi, cab, ride, rideshare", "car, driver, lift", "uber, ubercab, lyft, waymo, bolt, grab, didi, ola, cabify, careem, freenow"),
            AppPurpose("safety", "emergency, safety, sos", "help, ambulance, crash, accident"),
            AppPurpose("shop", "shop, shopping, market", "buy, order, purchase, store, groceries", "amazon, ebay, aliexpress, walmart, target, etsy, ikea, temu, shein, costco"),
            AppPurpose("spreadsheet", "spreadsheet, sheet, excel", "table, csv"),
            AppPurpose("table", "reservation, restaurant, dining", "book table, table, dinner, food, reserve, eat out", "opentable, resy, yelp, thefork"),
            AppPurpose("tasks", "task, todo, project", "to do, ticket, issue, work", "jira, trello, asana, todoist, linear"),
            AppPurpose("thermometer", "thermometer", "temperature, fever"),
            AppPurpose("transit", "transit, bus, train, metro, subway, tram, rail", "public transport, commute, ticket, fare", "citymapper, moovit"),
            AppPurpose("travel", "travel, flight, hotel, airline, trip, airport", "fly, vacation, booking, plane, ticket, lounge", "airbnb, expedia, tripadvisor, kayak"),
        )
    }
}
