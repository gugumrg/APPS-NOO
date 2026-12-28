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

private fun xmlEscape(value: String): String = value
    .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    .replace("\"", "&quot;").replace("'", "&apos;")

private fun excelColumn(index: Int): String {
    var n = index + 1
    var name = ""
    while (n > 0) {
        val rem = (n - 1) % 26
        name = ('A' + rem) + name
        n = (n - 1) / 26
    }
    return name
}

private fun addZipText(zip: java.util.zip.ZipOutputStream, path: String, content: String) {
    zip.putNextEntry(java.util.zip.ZipEntry(path))
    zip.write(content.toByteArray(Charsets.UTF_8))
    zip.closeEntry()
}

fun exportNooExcel(context: Context, uri: Uri, records: List<Noo>) {
    val headers = listOf("Tanggal", "Status", "Divisi", "Nama Toko", "Alamat", "Provinsi",
        "Kabupaten/Kota", "Kecamatan", "Desa/Kelurahan", "Pembayaran", "Limit Invoice",
        "Limit Rupiah", "Nama Pemilik", "NIK / No. KTP", "No. HP")
    val rows = buildList {
        add(headers)
        records.forEach { n ->
            add(listOf(formatNooDate(n.created), n.status, n.division, n.store, n.address, n.province,
                n.regency, n.district, n.village, n.payment, n.invoiceLimit, "Rp. ${n.rupiahLimit}",
                n.owner, n.ktp, n.phone))
        }
    }
    val sheet = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
<dimension ref="A1:O${rows.size}"/>
<sheetViews><sheetView workbookViewId="0"><pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews>
<sheetFormatPr defaultRowHeight="22"/>
<cols>
<col min="1" max="1" width="17" customWidth="1"/>
<col min="2" max="3" width="15" customWidth="1"/>
<col min="4" max="4" width="24" customWidth="1"/>
<col min="5" max="9" width="27" customWidth="1"/>
<col min="10" max="10" width="14" customWidth="1"/>
<col min="11" max="12" width="18" customWidth="1"/>
<col min="13" max="13" width="24" customWidth="1"/>
<col min="14" max="15" width="19" customWidth="1"/>
</cols>
<sheetData>""")
        rows.forEachIndexed { rowIndex, values ->
            val rowNumber = rowIndex + 1
            append("<row r=\"$rowNumber\"")
            if (rowIndex == 0) append(" ht=\"30\" customHeight=\"1\"")
            append(">")
            values.forEachIndexed { colIndex, value ->
                val ref = "${excelColumn(colIndex)}$rowNumber"
                val style = if (rowIndex == 0) 1 else 2
                append("<c r=\"$ref\" t=\"inlineStr\" s=\"$style\"><is><t xml:space=\"preserve\">${xmlEscape(value)}</t></is></c>")
            }
            append("</row>")
        }
        append("""</sheetData>
<autoFilter ref="A1:M${rows.size}"/>
<pageMargins left="0.25" right="0.25" top="0.5" bottom="0.5" header="0.2" footer="0.2"/>
<pageSetup paperSize="9" orientation="landscape" fitToWidth="1" fitToHeight="0"/>
<printOptions horizontalCentered="1"/>
</worksheet>""")
    }
    val styles = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
<fonts count="2"><font><sz val="10"/><name val="Arial"/></font><font><b/><color rgb="FFFFFFFF"/><sz val="10"/><name val="Arial"/></font></fonts>
<fills count="3"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill><fill><patternFill patternType="solid"><fgColor rgb="FF17365D"/><bgColor indexed="64"/></patternFill></fill></fills>
<borders count="2"><border/><border><left style="thin"><color rgb="FFD5DDE7"/></left><right style="thin"><color rgb="FFD5DDE7"/></right><top style="thin"><color rgb="FFD5DDE7"/></top><bottom style="thin"><color rgb="FFD5DDE7"/></bottom></border></borders>
<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
<cellXfs count="3"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/><xf numFmtId="0" fontId="1" fillId="2" borderId="1" xfId="0" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf><xf numFmtId="49" fontId="0" fillId="0" borderId="1" xfId="0" applyAlignment="1"><alignment vertical="center" wrapText="1"/></xf></cellXfs>
<cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles>
</styleSheet>"""
    val output = context.contentResolver.openOutputStream(uri)
        ?: throw IllegalStateException("Lokasi file Excel tidak dapat dibuka.")
    java.util.zip.ZipOutputStream(output).use { zip ->
        addZipText(zip, "[Content_Types].xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
<Default Extension="xml" ContentType="application/xml"/>
<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
<Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
</Types>""")
        addZipText(zip, "_rels/.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>""")
        addZipText(zip, "xl/workbook.xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
<sheets><sheet name="Rekap NOO" sheetId="1" r:id="rId1"/></sheets></workbook>""")
        addZipText(zip, "xl/_rels/workbook.xml.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>""")
        addZipText(zip, "xl/styles.xml", styles)
        addZipText(zip, "xl/worksheets/sheet1.xml", sheet)
    }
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
            row("PROVINSI",n.province)
            row("KABUPATEN / KOTA",n.regency)
            row("ALAMAT",n.address,24f)
            cell(0,12,y,14f); y+=14f
            row("KECAMATAN",n.district)
            row("DESA / KELURAHAN",n.village)
            row("STATUS PENGAJUAN",n.status,18f)
            cell(0,2,y,18f,"TUNAI / KREDIT",text); cell(2,3,y,18f,":",text,true); cell(3,6,y,18f,n.payment)
            cell(6,8,y,36f,"LIMIT INVOICE",text,true); cell(8,12,y,36f,n.invoiceLimit); y+=18f
            cell(0,2,y,18f,"LIMIT RUPIAH",text); cell(2,3,y,18f,":",text,true); cell(3,6,y,18f,"Rp. ${n.rupiahLimit}"); y+=18f
            row("PEMILIK TOKO",n.owner)
            row("NIK / NO. KTP",n.ktp)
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
