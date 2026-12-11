package com.nova.mikrotik

import android.content.Context
import android.content.Intent
import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.WebView
import android.webkit.WebViewClient

/** بطاقة هوتسبوت جاهزة للطباعة. time و data نصوص جاهزة للعرض (مثل 1h و 1G). */
class HsCard(
    val name: String,
    val password: String,
    val time: String,
    val data: String
)

// نحتفظ بمرجع حتى لا يجمع النظام الـ WebView قبل اكتمال التحميل
private var printHolder: WebView? = null

private fun esc(s: String): String = s
    .replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")
    .replace("\"", "&quot;")

private val CARD_CSS = """
@page { size: A4; margin: 8mm; }
body { margin: 0; font-family: sans-serif; }
.c { display: inline-block; vertical-align: top; box-sizing: border-box;
     width: 33.2%; padding: 1.5mm; page-break-inside: avoid; break-inside: avoid; }
.i { border: 1px dashed #444; border-radius: 3mm; padding: 3mm; text-align: center; }
.t { font-size: 11pt; font-weight: bold; margin-bottom: 2mm; }
.l { font-size: 8pt; color: #555; }
.v { font-size: 14pt; font-weight: bold; letter-spacing: 1px; direction: ltr;
     font-family: monospace; margin-bottom: 1mm; }
.m { font-size: 8pt; color: #333; margin-top: 2mm; }
""".trimIndent()

fun cardsHtml(title: String, cards: List<HsCard>): String {
    val sb = StringBuilder()
    sb.append("<!DOCTYPE html><html dir=\"rtl\" lang=\"ar\"><head><meta charset=\"utf-8\">")
    sb.append("<style>").append(CARD_CSS).append("</style></head><body>")
    for (c in cards) {
        sb.append("<div class=\"c\"><div class=\"i\">")
        sb.append("<div class=\"t\">").append(esc(title)).append("</div>")
        if (c.name == c.password) {
            sb.append("<div class=\"l\">رمز الدخول</div>")
            sb.append("<div class=\"v\">").append(esc(c.name)).append("</div>")
        } else {
            sb.append("<div class=\"l\">اسم المستخدم</div>")
            sb.append("<div class=\"v\">").append(esc(c.name)).append("</div>")
            sb.append("<div class=\"l\">كلمة المرور</div>")
            sb.append("<div class=\"v\">").append(esc(c.password)).append("</div>")
        }
        val info = ArrayList<String>()
        if (c.time.isNotBlank()) info += "المدة: ${c.time}"
        if (c.data.isNotBlank()) info += "الحجم: ${c.data}"
        if (info.isNotEmpty()) {
            sb.append("<div class=\"m\">").append(esc(info.joinToString("  •  "))).append("</div>")
        }
        sb.append("</div></div>")
    }
    sb.append("</body></html>")
    return sb.toString()
}

/** يفتح نافذة الطباعة في النظام (ومنها «حفظ كـ PDF»). يجب استدعاؤها من الخيط الرئيسي. */
fun printCards(ctx: Context, title: String, cards: List<HsCard>) {
    if (cards.isEmpty()) return
    val job = "Nova cards"
    val web = WebView(ctx)
    printHolder = web
    web.webViewClient = object : WebViewClient() {
        override fun onPageFinished(view: WebView?, url: String?) {
            val v = view ?: return
            val pm = ctx.getSystemService(Context.PRINT_SERVICE) as PrintManager
            pm.print(
                job,
                v.createPrintDocumentAdapter(job),
                PrintAttributes.Builder()
                    .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                    .build()
            )
        }
    }
    web.loadDataWithBaseURL(null, cardsHtml(title, cards), "text/html", "UTF-8", null)
}

/** مشاركة البطاقات كنص (واتساب، ملاحظات، ...). */
fun shareCards(ctx: Context, title: String, cards: List<HsCard>) {
    if (cards.isEmpty()) return
    val text = buildString {
        append(title).append('\\n')
        for (c in cards) {
            append(c.name)
            if (c.password != c.name) append("  ").append(c.password)
            append('\\n')
        }
    }
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    ctx.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
