package com.ace.pulse

var Store.pickingFile: Boolean
    get() = Store.prefs.getBoolean("__picking", false)
    set(v) {
        Store.prefs.edit().putBoolean("__picking", v).apply()
    }
