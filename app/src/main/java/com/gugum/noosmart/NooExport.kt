package com.gugum.noosmart

import android.content.Context
import android.net.Uri
import android.graphics.Paint
import android.graphics.pdf.PdfDocument

fun exportNooExcel(context: Context, uri: Uri, records: List<Noo>) {
    fun e(s: String) = s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;")
    val html = buildString {
        append("<html><head><meta charset='UTF-8'></head><body>")
        records.forEach { n ->
            append("<table border='1' cellspacing='0' cellpadding='4' style='border-collapse:collapse;width:100%;font-family:Arial;font-size:10pt'>")
            repeat(2) {
                append("<tr><th colspan='4' style='font-size:15pt;height:34px'>FORM PENGAJUAN CUSTOMER BARU (NOO)</th></tr>")
                fun row(label:String, value:String) { append("<tr><th align='left' style='width:25%;height:25px'>${e(label)}</th><td colspan='3'>${e(value)}</td></tr>") }
                row("DIVISI",n.division); row("NAMA TOKO",n.store); row("ALAMAT",n.address)
                row("DESA",n.village); row("KECAMATAN",n.district); row("TUNAI / KREDIT",n.payment)
                row("LIMIT INVOICE",n.invoiceLimit); row("LIMIT RUPIAH",n.rupiahLimit)
                row("PEMILIK TOKO",n.owner); row("NO. KTP/NPWP",n.ktp); row("NO. TELP / HP",n.phone)
                append("<tr><th colspan='4' style='height:92px'>TANDA TANGAN<br/><br/>PEMILIK TOKO: ${if(n.ownerSign.isBlank()) "________________" else "Ditandatangani"} &nbsp;&nbsp; SALESMAN: ${if(n.salesSign.isBlank()) "________________" else "Ditandatangani"}<br/><br/>MENGETAHUI: ________________ &nbsp;&nbsp; MENYETUJUI: ________________</th></tr>")
            }
            append("</table><br style='page-break-after:always'>")
        }
        append("</body></html>")
    }
    context.contentResolver.openOutputStream(uri)?.use { it.write(html.toByteArray(Charsets.UTF_8)) }
}

fun exportNooPdf(context: Context, uri: Uri, records: List<Noo>) {
    val doc = PdfDocument()
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.BLACK; textSize = 8f }
    records.forEachIndexed { index, n ->
        val page = doc.startPage(PdfDocument.PageInfo.Builder(595,842,index+1).create())
        val c = page.canvas
        repeat(2) { copy ->
            val top = if(copy==0) 28f else 435f
            p.textSize=12f; p.typeface=android.graphics.Typeface.DEFAULT_BOLD
            c.drawText("FORM PENGAJUAN CUSTOMER BARU (NOO)",145f,top+15f,p)
            p.textSize=8f; p.typeface=android.graphics.Typeface.DEFAULT
            val rows = listOf("DIVISI" to n.division,"NAMA TOKO" to n.store,"ALAMAT" to n.address,
                "DESA" to n.village,"KECAMATAN" to n.district,"TUNAI / KREDIT" to n.payment,
                "LIMIT INVOICE" to n.invoiceLimit,"LIMIT RUPIAH" to n.rupiahLimit,
                "PEMILIK TOKO" to n.owner,"NO. KTP/NPWP" to n.ktp,"NO. TELP / HP" to n.phone)
            var y=top+35f
            rows.forEach { (label,value) ->
                p.style=Paint.Style.STROKE; c.drawRect(35f,y,560f,y+25f,p)
                p.style=Paint.Style.FILL; p.typeface=android.graphics.Typeface.DEFAULT_BOLD
                c.drawText(label,43f,y+16f,p); p.typeface=android.graphics.Typeface.DEFAULT
                c.drawText(value.take(72),190f,y+16f,p); y+=25f
            }
            p.typeface=android.graphics.Typeface.DEFAULT_BOLD
            c.drawText("TANDA TANGAN",43f,y+15f,p)
            p.typeface=android.graphics.Typeface.DEFAULT
            val signY=y+72f
            c.drawLine(48f,signY,155f,signY,p); c.drawLine(190f,signY,300f,signY,p)
            c.drawLine(345f,signY,435f,signY,p); c.drawLine(460f,signY,550f,signY,p)
            c.drawText("PEMILIK TOKO",65f,signY+12f,p); c.drawText("SALESMAN",220f,signY+12f,p)
            c.drawText("SESKO",375f,signY+12f,p); c.drawText("OM",495f,signY+12f,p)
            drawSignature(c,n.ownerSign,48f,y+5f,p); drawSignature(c,n.salesSign,190f,y+5f,p)
        }
        doc.finishPage(page)
    }
    context.contentResolver.openOutputStream(uri)?.use { doc.writeTo(it) }
    doc.close()
}

private fun drawSignature(c: android.graphics.Canvas, data: String, left: Float, top: Float, paint: Paint) {
    if(data.isBlank()) return
    val ink=Paint(Paint.ANTI_ALIAS_FLAG).apply { color=android.graphics.Color.BLACK; style=Paint.Style.STROKE; strokeWidth=1.6f }
    var prev: android.graphics.PointF?=null
    data.split(";").forEach { s ->
        val xy=s.split(",")
        if(xy.size==2) runCatching {
            val pt=android.graphics.PointF(left+xy[0].toFloat()*0.45f,top+xy[1].toFloat()*0.45f)
            prev?.let { c.drawLine(it.x,it.y,pt.x,pt.y,ink) }; prev=pt
        }
    }
}
