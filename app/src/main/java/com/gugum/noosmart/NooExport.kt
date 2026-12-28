package com.gugum.noosmart

import android.content.Context
import android.net.Uri
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument

private fun formatNooDate(created: Long): String =
    java.text.SimpleDateFormat("dd MMMM yyyy", java.util.Locale("id"))
        .format(java.util.Date(created))

private fun htmlEscape(s: String) = s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;")

private fun groupNooForPages(records: List<Noo>): List<List<Noo>> {
    val remaining = records.distinctBy { it.id }.toMutableList()
    val pages = mutableListOf<List<Noo>>()
    while (remaining.isNotEmpty()) {
        val first = remaining.removeAt(0)
        val group = mutableListOf(first)
        val secondIndex = remaining.indexOfFirst { it.store.trim().equals(first.store.trim(), ignoreCase = true).not() }
        if (secondIndex >= 0) group += remaining.removeAt(secondIndex)
        pages += group
    }
    return pages
}

fun exportNooExcel(context: Context, uri: Uri, records: List<Noo>) {
    val widths = listOf(9,8,2,15,15,15,8,8,8,9,10,10)
    val html = buildString {
        append("<html><head><meta charset='UTF-8'><style>")
        append("@page{size:A4 portrait;margin:8mm}*{box-sizing:border-box}body{font-family:Arial,sans-serif;margin:0;color:#111}.sheet{page-break-after:always;display:flex;flex-direction:column;gap:7mm}.sheet:last-child{page-break-after:auto}table{border-collapse:collapse;table-layout:fixed;width:100%;margin:0;page-break-inside:avoid;border:1.2px solid #222}td{border:1px solid #555;padding:3px 4px;font-size:9pt;vertical-align:middle;overflow-wrap:anywhere}.title{font-size:15pt;font-weight:bold;text-align:center;height:30px;border:1.4px solid #222;letter-spacing:.3px}.blank{height:17px}.field{height:22px}.label{white-space:nowrap;font-weight:600;background:#f2f4f7}.colon{text-align:center}.sighead{height:20px;text-align:center;font-size:8pt;font-weight:bold;background:#f2f4f7}.sigbox{height:58px;text-align:center;vertical-align:bottom}.siglabel{height:18px;text-align:center;font-size:7.5pt;font-weight:bold}.sign{font-family:cursive;font-size:16pt;font-style:italic;color:#111}.docdate{font-size:8pt;text-align:right;color:#333;padding:3px 5px;border:0}</style></head><body>")
        groupNooForPages(records).forEach { group ->
            append("<div class='sheet'>")
            group.forEach { n ->
                append("<table><colgroup>")
                widths.forEach { append("<col style='width:$it%'>") }
                append("</colgroup>")
                append("<tr><td class='title' colspan='12'>FORM PENGAJUAN CUSTOMER BARU (NOO)</td></tr>")
                append("<tr><td class='docdate' colspan='12'>Tanggal pengajuan: ${formatNooDate(n.created)}</td></tr>")
                append("<tr class='blank'><td colspan='10'></td><td colspan='2' style='height:30px'></td></tr>")
                append("<tr><td colspan='10'></td><td colspan='2' style='text-align:center;font-size:7pt'>KODE CUSTOMER</td></tr>")
                fun row(label:String, value:String, height:Float=22f) {
                    append("<tr><td class='label' colspan='2' style='height:${height.toInt()}px'>${htmlEscape(label)}</td><td class='colon'>:</td><td colspan='9'>${htmlEscape(value)}</td></tr>")
                }
                row("DIVISI",n.division,18f)
                row("NAMA TOKO",n.store,18f)
                row("ALAMAT",n.address,30f)
                append("<tr><td colspan='12' style='height:17px'></td></tr>")
                row("DESA",n.village,18f)
                row("KECAMATAN",n.district,18f)
                append("<tr><td colspan='2'>TUNAI / KREDIT</td><td class='colon'>:</td><td colspan='3'>${htmlEscape(n.payment)}</td><td colspan='2' rowspan='2' style='text-align:center;vertical-align:middle'>LIMIT INVOICE</td><td colspan='4' rowspan='2'>${htmlEscape(n.invoiceLimit)}</td></tr>")
                append("<tr><td colspan='2'>LIMIT RUPIAH</td><td class='colon'>:</td><td colspan='3'>Rp. ${htmlEscape(n.rupiahLimit)}</td></tr>")
                row("PEMILIK TOKO",n.owner,18f)
                row("NO. KTP/NPWP",n.ktp,18f)
                row("NO. TELP / HP",n.phone,18f)
                append("<tr><td class='sighead' colspan='2'>TANDA TANGAN</td><td class='sighead' colspan='3'>YANG MENGAJUKAN</td><td class='sighead' colspan='3'>MENGETAHUI</td><td class='sighead' colspan='4'>MENYETUJUI</td></tr>")
                append("<tr><td class='sigbox' colspan='2'>${signatureText(n.ownerSign)}</td><td class='sigbox' colspan='3'>${signatureText(n.salesSign)}</td><td class='sigbox' colspan='3'></td><td class='sigbox' colspan='4'></td></tr>")
                append("<tr><td class='siglabel' colspan='2'>PEMILIK TOKO</td><td class='siglabel' colspan='3'>SALESMAN</td><td class='siglabel' colspan='2'>SESKO</td><td class='siglabel' colspan='2'>OM</td><td colspan='3'></td></tr>")
                append("</table>")
            }
            append("</div>")
        }
        append("</body></html>")
    }
    context.contentResolver.openOutputStream(uri)?.use { it.write(html.toByteArray(Charsets.UTF_8)) }
}

private fun signatureText(data: String): String =
    if (data.isBlank()) "" else "<span class='sign'>✓</span>"

fun exportNooPdf(context: Context, uri: Uri, records: List<Noo>) {
    val doc = PdfDocument()
    val pageW = 595f
        val left = 12f
    val right = 583f
    val formW = right-left
    val col = floatArrayOf(0f,54f,108f,126f,201f,276f,351f,391f,431f,471f,511f,547f,571f)
    val scale = formW / 571f
    val heights = floatArrayOf(20f,14f,14f,18f,18f,24f,14f,18f,18f,18f,18f,18f,18f,18f,16f,48f,16f)
    groupNooForPages(records).forEachIndexed { pageIndex, group ->
        val page = doc.startPage(PdfDocument.PageInfo.Builder(595,842,pageIndex+1).create())
        val c = page.canvas
        group.forEachIndexed { formIndex, n ->
            val top = if (formIndex == 0) 8f else 425f
            val x = FloatArray(col.size) { left + col[it]*scale }
            var y = top
            val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.BLACK; style=Paint.Style.STROKE; strokeWidth=0.75f }
            val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.BLACK; textSize=9.2f; typeface=Typeface.DEFAULT }
            val bold = Paint(text).apply { typeface=Typeface.DEFAULT_BOLD }
            fun cell(c1:Int,c2:Int,yy:Float,hh:Float,value:String="",p:Paint=text,center:Boolean=false) {
                c.drawRect(x[c1],yy,x[c2],yy+hh,line)
                if(value.isNotEmpty()) {
                    val maxW=x[c2]-x[c1]-5f
                    var s=value
                    while(s.isNotEmpty() && p.measureText(s)>maxW) s=s.dropLast(1)
                    val tx=if(center) x[c1]+(x[c2]-x[c1]-p.measureText(s))/2 else x[c1]+3f
                    c.drawText(s,tx,yy+hh/2f+2.5f,p)
                }
            }
            val titleH=heights[0]
            cell(0,12,y,titleH,"",bold,true)
            bold.textSize=13.5f
            c.drawText("FORM PENGAJUAN CUSTOMER BARU (NOO)",(pageW-bold.measureText("FORM PENGAJUAN CUSTOMER BARU (NOO)"))/2,y+14.5f,bold)
            bold.textSize=9f
            y+=titleH
            val datePaint = Paint(text).apply { textSize=7.5f; textAlign=Paint.Align.RIGHT }
            c.drawText("Tanggal pengajuan: ${formatNooDate(n.created)}",right-4f,y+10f,datePaint)
            y+=12f
            cell(0,10,y,heights[1]); cell(10,12,y,heights[1]+heights[2])
            y+=heights[1]
            cell(10,12,y,heights[2],"KODE CUSTOMER",text,true); y+=heights[2]
            fun row(label:String,value:String,h:Float=22f) {
                cell(0,2,y,h,label,text); cell(2,3,y,h,":",text,true); cell(3,12,y,h,value,text); y+=h
            }
            row("DIVISI",n.division)
            row("NAMA TOKO",n.store)
            row("ALAMAT",n.address,24f)
            cell(0,12,y,14f); y+=14f
            row("DESA",n.village)
            row("KECAMATAN",n.district)
            cell(0,2,y,18f,"TUNAI / KREDIT",text); cell(2,3,y,18f,":",text,true); cell(3,6,y,18f,n.payment)
            cell(6,8,y,36f,"LIMIT INVOICE",text,true); cell(8,12,y,36f,n.invoiceLimit); y+=18f
            cell(0,2,y,18f,"LIMIT RUPIAH",text); cell(2,3,y,18f,":",text,true); cell(3,6,y,18f,"Rp. ${n.rupiahLimit}"); y+=18f
            row("PEMILIK TOKO",n.owner)
            row("NO. KTP/NPWP",n.ktp)
            row("NO. TELP / HP",n.phone)
            val sh=16f
            cell(0,2,y,sh,"TANDA TANGAN",text,true); cell(2,5,y,sh,"YANG MENGAJUKAN",text,true)
            cell(5,8,y,sh,"MENGETAHUI",text,true); cell(8,12,y,sh,"MENYETUJUI",text,true); y+=sh
            val boxH=48f
            cell(0,2,y,boxH); cell(2,5,y,boxH); cell(5,8,y,boxH); cell(8,12,y,boxH)
            drawSignature(c,n.ownerSign,x[0]+4f,y+4f,(x[2]-x[0]-8f),boxH-8f)
            drawSignature(c,n.salesSign,x[2]+4f,y+4f,(x[5]-x[2]-8f),boxH-8f)
            y+=boxH
            cell(0,2,y,16f,"PEMILIK TOKO",text,true); cell(2,5,y,16f,"SALESMAN",text,true)
            cell(5,7,y,16f,"SESKO",text,true); cell(7,9,y,16f,"OM",text,true); cell(9,12,y,16f)
        }
        val footer = Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.DKGRAY; textSize=7f; textAlign=Paint.Align.CENTER }
        c.drawText("DOKUMEN INTERNAL • FORM PENGAJUAN CUSTOMER BARU",pageW/2f,830f,footer)
        c.drawText("Halaman ${pageIndex+1}",right,830f,Paint(footer).apply { textAlign=Paint.Align.RIGHT })
        doc.finishPage(page)
    }
    context.contentResolver.openOutputStream(uri)?.use { doc.writeTo(it) }
    doc.close()
}

private fun drawSignature(c: Canvas, data: String, left: Float, top: Float, width: Float, height: Float) {
    if (data.isBlank()) return
    val pts = data.split(";").mapNotNull { s ->
        val xy=s.split(",")
        if (xy.size!=2) null else runCatching { android.graphics.PointF(xy[0].toFloat(),xy[1].toFloat()) }.getOrNull()
    }
    if (pts.size<2) return
    val maxX=(pts.maxOf { it.x }).coerceAtLeast(1f); val maxY=(pts.maxOf { it.y }).coerceAtLeast(1f)
    val minX=pts.minOf { it.x }; val minY=pts.minOf { it.y }
    val sx=width/(maxX-minX).coerceAtLeast(1f); val sy=height/(maxY-minY).coerceAtLeast(1f)
    val factor=minOf(sx,sy,1.5f)
    val ink=Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.BLACK; style=Paint.Style.STROKE; strokeWidth=1.25f }
    val path=Path()
    pts.forEachIndexed { i,p ->
        val px=left+(p.x-minX)*factor; val py=top+(p.y-minY)*factor
        if(i==0) path.moveTo(px,py) else path.lineTo(px,py)
    }
    c.drawPath(path,ink)
}
