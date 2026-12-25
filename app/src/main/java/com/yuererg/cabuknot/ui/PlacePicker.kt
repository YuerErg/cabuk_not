package com.yuererg.cabuknot.ui

import android.app.Activity
import android.app.AlertDialog
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.ListView
import android.widget.TextView
import com.yuererg.cabuknot.core.Place
import com.yuererg.cabuknot.data.Places

/** İl ya da ilçe seçtirir. Boşken iller listelenir; yazdıkça ilçeler de gelir. */
fun pickPlace(activity: Activity, skin: Skin, onPick: (Place) -> Unit): AlertDialog {
    var shown = Places.search(activity, "")
    val adapter = object : BaseAdapter() {
        override fun getCount() = shown.size
        override fun getItem(position: Int) = shown[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
            (convertView as? TextView ?: skin.label(16, 600).apply {
                setPadding(skin.dp(24), skin.dp(14), skin.dp(24), skin.dp(14))
                minHeight = skin.dp(52)
            }).apply { text = shown[position].label }
    }
    val empty = skin.label(14, 500, skin.muted, "Bulunamadı. İl ya da ilçe adını yaz.").apply {
        setPadding(skin.dp(24), skin.dp(16), skin.dp(24), skin.dp(16))
        show(false)
    }
    val search = EditText(activity).apply {
        skin.style(this, 16, 500, skin.text)
        hint = "İlçe ya da il: kadıköy"
        setHintTextColor(skin.muted)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        background = skin.box(skin.background, 14)
        setPadding(skin.dp(14), skin.dp(12), skin.dp(14), skin.dp(12))
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                shown = Places.search(activity, s.toString())
                adapter.notifyDataSetChanged()
                empty.show(shown.isEmpty())
            }
        })
    }
    val list = ListView(activity).apply {
        divider = null
        this.adapter = adapter
    }
    val content = skin.column().apply {
        addView(search, skin.size(MATCH, WRAP, left = 20, top = 8, right = 20, bottom = 8))
        addView(empty, skin.size(MATCH, WRAP))
        addView(list, skin.size(MATCH, 320))
    }
    val dialog = AlertDialog.Builder(activity).setTitle("Neredesin?").setView(content).setNegativeButton("Vazgeç", null).create()
    list.setOnItemClickListener { _, _, position, _ ->
        dialog.dismiss()
        onPick(shown[position])
    }
    dialog.show()
    return dialog
}
