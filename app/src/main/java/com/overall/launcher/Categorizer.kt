package com.overall.launcher

import android.content.pm.ApplicationInfo

/**
 * Picks a default category for an app. Order of preference:
 * 1. a list of well-known package names,
 * 2. keywords that are very specific (banks, wallets, smart-home brands…),
 * 3. the category the developer declared in the app's manifest,
 * 4. broader keywords in the package name / label,
 * 5. "Other".
 * Users can override any of this per app.
 */
object Categorizer {

    private val exact = mapOf(
        // Messages
        "com.google.android.dialer" to "messages", "com.android.dialer" to "messages",
        "com.google.android.apps.messaging" to "messages", "com.android.mms" to "messages",
        "com.google.android.contacts" to "messages", "com.android.contacts" to "messages",
        "com.google.android.gm" to "messages", "com.microsoft.office.outlook" to "messages",
        "com.whatsapp" to "messages", "org.telegram.messenger" to "messages",
        "org.thoughtcrime.securesms" to "messages", "com.discord" to "messages",
        "com.facebook.orca" to "messages", "com.google.android.apps.tachyon" to "messages",
        "com.Slack" to "work", "com.microsoft.teams" to "work",
        // Social
        "com.facebook.katana" to "social", "com.instagram.android" to "social",
        "com.instagram.barcelona" to "social", "com.twitter.android" to "social",
        "xyz.blueskyweb.app" to "social", "com.bluesky.app" to "social",
        "com.reddit.frontpage" to "social", "com.snapchat.android" to "social",
        "com.linkedin.android" to "social", "com.pinterest" to "social",
        "com.zhiliaoapp.musically" to "social", "org.joinmastodon.android" to "social",
        // Entertainment
        "com.google.android.youtube" to "entertainment", "com.netflix.mediaclient" to "entertainment",
        "tv.twitch.android.app" to "entertainment", "com.plexapp.android" to "entertainment",
        "com.disney.disneyplus" to "entertainment", "com.hulu.plus" to "entertainment",
        "com.amazon.avod.thirdpartyclient" to "entertainment", "com.wbd.stream" to "entertainment",
        "com.google.android.apps.youtube.unplugged" to "entertainment",
        "com.amazon.kindle" to "entertainment", "com.google.android.apps.books" to "entertainment",
        "com.google.android.apps.magazines" to "entertainment",
        // Music
        "com.google.android.apps.youtube.music" to "music", "com.spotify.music" to "music",
        "com.pandora.android" to "music", "com.soundcloud.android" to "music",
        "com.amazon.mp3" to "music", "com.audible.application" to "music",
        "com.google.android.apps.podcasts" to "music", "au.com.shiftyjelly.pocketcasts" to "music",
        // Photos
        "com.google.android.apps.photos" to "photos", "com.google.android.GoogleCamera" to "photos",
        "com.adobe.lrmobile" to "photos", "com.vsco.cam" to "photos", "com.adobe.psmobile" to "photos",
        // Money
        "com.google.android.apps.walletnfcrel" to "money", "com.paypal.android.p2pmobile" to "money",
        "com.venmo" to "money", "com.squareup.cash" to "money", "com.zellepay.zelle" to "money",
        "com.chase.sig.android" to "money", "com.wf.wellsfargomobile" to "money",
        "com.infonow.bofa" to "money", "com.konylabs.capitalone" to "money",
        "com.citi.citimobile" to "money", "com.usaa.mobile.android.usaa" to "money",
        "com.robinhood.android" to "money", "com.fidelity.android" to "money",
        "com.vanguard" to "money", "com.coinbase.android" to "money", "com.creditkarma.mobile" to "money",
        "com.intuit.mint" to "money", "com.americanexpress.android.acctsvcs.us" to "money",
        "com.discoverfinancial.mobile" to "money",
        // Shopping
        "com.amazon.mShop.android.shopping" to "shopping", "com.ebay.mobile" to "shopping",
        "com.walmart.android" to "shopping", "com.target.ui" to "shopping",
        "com.einnovation.temu" to "shopping", "com.zzkko" to "shopping", "com.etsy.android" to "shopping",
        "com.dd.doordash" to "shopping", "com.ubercab.eats" to "shopping",
        "com.grubhub.android" to "shopping", "com.instacart.client" to "shopping",
        "com.swappa.app" to "shopping",
        // Health
        "com.google.android.apps.fitness" to "health", "com.google.android.apps.healthdata" to "health",
        "com.fitbit.FitbitMobile" to "health", "com.strava" to "health", "com.myfitnesspal.android" to "health",
        "com.calm.android" to "health", "com.getsomeheadspace.android" to "health",
        // Travel
        "com.google.android.apps.maps" to "travel", "com.waze" to "travel", "com.ubercab" to "travel",
        "me.lyft.android" to "travel", "com.google.android.apps.weather" to "travel",
        "com.airbnb.android" to "travel", "com.delta.mobile.android" to "travel",
        "com.aa.android" to "travel", "com.southwestairlines.mobile" to "travel",
        "com.expedia.bookings" to "travel", "com.booking" to "travel",
        // Home
        "com.google.android.apps.chromecast.app" to "home", "com.amazon.dee.app" to "home",
        "com.philips.lighting.hue2" to "home", "com.ring.android" to "home",
        "com.nest.android" to "home", "com.samsung.android.oneconnect" to "home",
        "com.tplink.kasa_android" to "home", "com.tuya.smartlife" to "home",
        "com.wyze" to "home", "com.ecobee.athenamobile" to "home",
        // Work
        "com.google.android.calendar" to "work", "com.google.android.keep" to "work",
        "com.google.android.apps.docs" to "work", "com.google.android.apps.docs.editors.docs" to "work",
        "com.google.android.apps.docs.editors.sheets" to "work",
        "com.google.android.apps.docs.editors.slides" to "work",
        "notion.id" to "work", "com.microsoft.office.officehubrow" to "work",
        "com.todoist" to "work", "com.anthropic.claude" to "work", "com.openai.chatgpt" to "work",
        // Tools
        "com.android.settings" to "tools", "com.android.vending" to "tools", "com.overall.launcher" to "tools",
        "com.google.android.calculator" to "tools", "com.google.android.deskclock" to "tools",
        "com.google.android.apps.nbu.files" to "tools", "com.google.android.documentsui" to "tools",
        "com.android.chrome" to "tools", "org.mozilla.firefox" to "tools", "com.brave.browser" to "tools",
        "com.duckduckgo.mobile.android" to "tools", "com.google.android.apps.wellbeing" to "tools",
        "com.google.android.googlequicksearchbox" to "tools",
    )

    // Very specific words: checked before the developer-declared category,
    // because many finance/shopping/home apps declare something unhelpful.
    private val strong = listOf(
        "bank" to "money", "banking" to "money", "wallet" to "money", "finance" to "money",
        "credit" to "money", "invest" to "money", "budget" to "money", "crypto" to "money",
        "pay" to "money", "venmo" to "money", "zelle" to "money", "trading" to "money",
        "smarthome" to "home", "smart home" to "home", "thermostat" to "home", "doorbell" to "home",
        "alexa" to "home", "homekit" to "home", "lighting" to "home", "hue" to "home",
        "fitness" to "health", "workout" to "health", "health" to "health", "meditat" to "health",
        "pharmacy" to "health", "doctor" to "health", "medical" to "health", "sleep" to "health",
        "podcast" to "music", "audiobook" to "music", "radio" to "music",
    )

    // Broader words, used after the declared category.
    private val keywords = listOf(
        "game" to "games",
        "dialer" to "messages", "messag" to "messages", "contacts" to "messages", "chat" to "messages",
        "mail" to "messages", "sms" to "messages", "phone" to "messages",
        "social" to "social",
        "camera" to "photos", "gallery" to "photos", "photo" to "photos",
        "music" to "music", "audio" to "music",
        "video" to "entertainment", "player" to "entertainment", "stream" to "entertainment",
        "tv" to "entertainment", "movie" to "entertainment", "news" to "entertainment",
        "reader" to "entertainment", "book" to "entertainment", "comic" to "entertainment",
        "shop" to "shopping", "store" to "shopping", "food" to "shopping", "deliver" to "shopping",
        "grocer" to "shopping", "restaurant" to "shopping",
        "maps" to "travel", "weather" to "travel", "transit" to "travel", "navigation" to "travel",
        "travel" to "travel", "airline" to "travel", "flight" to "travel", "hotel" to "travel",
        "home" to "home",
        "calendar" to "work", "notes" to "work", "office" to "work", "docs" to "work",
        "task" to "work", "todo" to "work", "scanner" to "work",
        "calculator" to "tools", "clock" to "tools", "files" to "tools", "browser" to "tools",
        "settings" to "tools", "launcher" to "tools", "theme" to "tools", "wallpaper" to "tools",
        "vpn" to "tools", "security" to "tools", "backup" to "tools", "manager" to "tools",
        "tool" to "tools", "util" to "tools",
    )

    fun categorize(ai: ApplicationInfo, label: String): String {
        exact[ai.packageName]?.let { return it }
        val hay = (ai.packageName + " " + label).lowercase()
        for ((kw, cat) in strong) if (hay.contains(kw)) return cat

        when (ai.category) {
            ApplicationInfo.CATEGORY_GAME -> return "games"
            ApplicationInfo.CATEGORY_AUDIO -> return "music"
            ApplicationInfo.CATEGORY_VIDEO -> return "entertainment"
            ApplicationInfo.CATEGORY_IMAGE -> return "photos"
            ApplicationInfo.CATEGORY_SOCIAL -> return "social"
            ApplicationInfo.CATEGORY_NEWS -> return "entertainment"
            ApplicationInfo.CATEGORY_MAPS -> return "travel"
            ApplicationInfo.CATEGORY_PRODUCTIVITY -> return "work"
            ApplicationInfo.CATEGORY_ACCESSIBILITY -> return "tools"
            else -> {}
        }

        for ((kw, cat) in keywords) if (hay.contains(kw)) return cat
        return Defaults.LOST
    }
}
