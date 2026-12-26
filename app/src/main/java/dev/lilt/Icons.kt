package dev.lilt

// Lucide icons, see assets/licenses/Lucide.txt
internal fun glyphResource(name: String) = when (name) {
    "arrow-left" -> R.drawable.ic_arrow_left
    "bookmark" -> R.drawable.ic_bookmark
    "bookmark-check" -> R.drawable.ic_bookmark_check
    "type" -> R.drawable.ic_type
    "share-2" -> R.drawable.ic_share_2
    "external-link" -> R.drawable.ic_external_link
    "messages" -> R.drawable.ic_messages
    "mail" -> R.drawable.ic_mail
    "check" -> R.drawable.ic_check
    "plus" -> R.drawable.ic_plus
    "minus" -> R.drawable.ic_minus
    "more-horizontal" -> R.drawable.ic_more_horizontal
    "x" -> R.drawable.ic_x
    "sun" -> R.drawable.ic_sun
    "moon" -> R.drawable.ic_moon
    "settings-2" -> R.drawable.ic_settings_2
    "globe" -> R.drawable.ic_globe
    "book-open" -> R.drawable.ic_book_open
    "rss" -> R.drawable.ic_rss
    "compass" -> R.drawable.ic_compass
    "library" -> R.drawable.ic_library
    "search" -> R.drawable.ic_search
    "refresh-cw" -> R.drawable.ic_refresh_cw
    "list-filter" -> R.drawable.ic_list_filter
    "check-check" -> R.drawable.ic_check_check
    "chevron-down" -> R.drawable.ic_chevron_down
    "chevron-up" -> R.drawable.ic_chevron_up
    "chevron-left" -> R.drawable.ic_chevron_left
    "chevron-right" -> R.drawable.ic_chevron_right
    "arrow-up" -> R.drawable.ic_arrow_up
    "arrow-right" -> R.drawable.ic_arrow_right
    "arrow-up-right" -> R.drawable.ic_arrow_up_right
    "sparkles" -> R.drawable.ic_sparkles
    "heart" -> R.drawable.ic_heart
    "volume-2" -> R.drawable.ic_volume_2
    "star" -> R.drawable.ic_star
    "coffee" -> R.drawable.ic_coffee
    "palette" -> R.drawable.ic_palette
    "atom" -> R.drawable.ic_atom
    "cpu" -> R.drawable.ic_cpu
    "landmark" -> R.drawable.ic_landmark
    "leaf" -> R.drawable.ic_leaf
    "newspaper" -> R.drawable.ic_newspaper
    "feather" -> R.drawable.ic_feather
    "orbit" -> R.drawable.ic_orbit
    "clock-3" -> R.drawable.ic_clock_3
    "eye-off" -> R.drawable.ic_eye_off
    "circle-check" -> R.drawable.ic_circle_check
    "inbox" -> R.drawable.ic_inbox
    "folder-open" -> R.drawable.ic_folder_open
    "mail-open" -> R.drawable.ic_mail_open
    "wifi-off" -> R.drawable.ic_wifi_off
    "earth" -> R.drawable.ic_earth
    "telescope" -> R.drawable.ic_telescope
    "lightbulb" -> R.drawable.ic_lightbulb
    "pen-tool" -> R.drawable.ic_pen_tool
    "headphones" -> R.drawable.ic_headphones
    "gamepad-2" -> R.drawable.ic_gamepad_2
    "sliders-horizontal" -> R.drawable.ic_sliders_horizontal
    "image-off" -> R.drawable.ic_image_off
    else -> error("Unknown glyph: $name")
}
