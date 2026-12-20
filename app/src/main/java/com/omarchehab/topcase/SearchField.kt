package com.omarchehab.topcase

import android.annotation.SuppressLint
import android.content.Context
import com.omarchehab.topcase.core.TextEdit

/** Where a search is typed. */
@SuppressLint("ViewConstructor")
class SearchField(context: Context, name: String, onTap: () -> Unit, onClear: () -> Unit) : TextBox(context, R.drawable.ic_search, name, lines = false, onClear) {

    init {
        setOnClickListener { onTap() }
        field.setOnClickListener { onTap() }
    }

    /** [typing]: the keys type here. [found]: something matches. */
    fun show(query: TextEdit, typing: Boolean, found: Boolean, listening: Boolean, told: String?) {
        waits(listening, told)
        field.setTextColor(if (found) Look.TEXT else Look.MUTED)
        clearable = query.text.isNotEmpty()
        write(query, typing)
    }
}
