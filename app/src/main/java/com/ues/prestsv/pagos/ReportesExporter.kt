@file:Suppress("SpellCheckingInspection")

package com.ues.prestsv.pagos

import android.content.ContentValues
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ReportesExporter {

    // Colores precompilados (elimina todas las advertencias de String.toColorInt)
    private const val COLOR_PRIMARY = 0xFF1E3A8A.toInt()
    private const val COLOR_TEXT_DARK = 0xFF0F172A.toInt()
    private const val COLOR_TEXT_SLATE = 0xFF334155.toInt()
    private const val COLOR_BG_HEADER = 0xFFF1F5F9.toInt()
    private const val COLOR_BG_TOTAL = 0xFFE2E8F0.toInt()
    private const val COLOR_BORDER = 0xFFCBD5E1.toInt()
    private const val COLOR_SUCCESS = 0xFF059669.toInt()

    private fun formatoMoneda(): NumberFormat = NumberFormat.getCurrencyInstance(Locale.US)

    private fun formatearFecha(fecha: Date): String =
        SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(fecha)

    private fun estadoLegible(estadoRaw: String): String {
        return when (estadoRaw.trim().uppercase(Locale.ROOT)) {
            "AL_DIA", "AL DIA", "AL DÍA" -> "Al día"
            "EN_MORA", "EN MORA" -> "En mora"
            "FINALIZADO" -> "Finalizado"
            else -> estadoRaw
        }
    }

    private fun sanitizarNombreArchivo(texto: String): String {
        return texto.replace("[^a-zA-Z0-9_-]".toRegex(), "_")
    }

    // 1. EXPORTAR UN SOLO PRÉSTAMO (CSV COMPATIBLE CON EXCEL UTF-8 BOM)
    fun exportarPrestamoCSV(
        context: Context,
        clienteNombre: String,
        clienteDui: String,
        grupo: PrestamoHistorialGroup
    ): String {
        val estado = estadoLegible(grupo.estado)
        val sb = StringBuilder("\uFEFF")
        sb.append("REPORTE DE CRÉDITO INDIVIDUAL - PRESTSV\n")
        sb.append("Cliente: \"$clienteNombre\",DUI: \"$clienteDui\"\n")
        sb.append("Crédito: \"${grupo.tituloPrestamo}\",Monto Total: ${grupo.montoTotal},Estado: \"$estado\"\n\n")
        sb.append("Concepto,Monto Pagado ($),Mora Incluida ($),Fecha Pago\n")

        for (p in grupo.pagos) {
            sb.append("\"${p.tipoPago}\",${p.montoPagado},${p.moraPagada},\"${formatearFecha(p.fecha)}\"\n")
        }
        sb.append("\n,TOTAL RECAUDADO EN PRÉSTAMO:,${grupo.totalAbonado}\n")

        val fileName = "Reporte_${sanitizarNombreArchivo(grupo.tituloPrestamo)}_${sanitizarNombreArchivo(clienteDui)}_${System.currentTimeMillis()}.csv"
        guardarEnDescargas(context, fileName, "text/csv") {
            it.write(sb.toString().toByteArray(Charsets.UTF_8))
        }
        return fileName
    }

    // 2. EXPORTAR UN SOLO PRÉSTAMO (PDF MULTI-PÁGINA)
    fun exportarPrestamoPDF(
        context: Context,
        clienteNombre: String,
        clienteDui: String,
        grupo: PrestamoHistorialGroup
    ): String {
        val moneda = formatoMoneda()
        val pdfDocument = PdfDocument()
        var pageNumber = 1
        var page = pdfDocument.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNumber).create())
        var canvas: Canvas = page.canvas
        val paint = Paint()
        val estado = estadoLegible(grupo.estado)

        fun dibujarEncabezado(c: Canvas) {
            paint.color = COLOR_PRIMARY
            paint.textSize = 18f
            paint.isFakeBoldText = true
            c.drawText("PrestSV - Reporte de ${grupo.tituloPrestamo}", 40f, 45f, paint)

            paint.color = Color.DKGRAY
            paint.textSize = 10f
            paint.isFakeBoldText = false
            c.drawText("Cliente: $clienteNombre  |  DUI: $clienteDui  |  Pág. $pageNumber", 40f, 63f, paint)
            c.drawText("Monto Crédito: ${moneda.format(grupo.montoTotal)}  |  Estado: $estado", 40f, 78f, paint)

            paint.color = COLOR_BG_HEADER
            c.drawRect(40f, 92f, 555f, 112f, paint)

            paint.color = COLOR_PRIMARY
            paint.textSize = 10f
            paint.isFakeBoldText = true
            c.drawText("CONCEPTO", 48f, 106f, paint)
            c.drawText("FECHA Y HORA", 260f, 106f, paint)
            c.drawText("MONTO PAGADO", 440f, 106f, paint)

            paint.color = COLOR_BORDER
            paint.strokeWidth = 1f
            c.drawLine(40f, 112f, 555f, 112f, paint)
        }

        dibujarEncabezado(canvas)
        var yPos = 132f

        for (pago in grupo.pagos) {
            if (yPos > 750f) {
                pdfDocument.finishPage(page)
                pageNumber++
                page = pdfDocument.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNumber).create())
                canvas = page.canvas
                dibujarEncabezado(canvas)
                yPos = 132f
            }

            paint.color = COLOR_TEXT_DARK
            paint.textSize = 10f
            paint.isFakeBoldText = true
            canvas.drawText(pago.tipoPago, 48f, yPos, paint)

            paint.isFakeBoldText = false
            paint.color = Color.GRAY
            canvas.drawText(formatearFecha(pago.fecha), 260f, yPos, paint)

            paint.isFakeBoldText = true
            paint.color = COLOR_SUCCESS
            canvas.drawText("+ ${moneda.format(pago.montoPagado)}", 440f, yPos, paint)

            yPos += 24f
        }

        if (yPos > 750f) {
            pdfDocument.finishPage(page)
            pageNumber++
            page = pdfDocument.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNumber).create())
            canvas = page.canvas
            dibujarEncabezado(canvas)
            yPos = 132f
        }

        paint.color = COLOR_BG_TOTAL
        canvas.drawRect(40f, yPos, 555f, yPos + 30f, paint)

        paint.color = COLOR_TEXT_DARK
        paint.textSize = 11f
        paint.isFakeBoldText = true
        canvas.drawText("Total Recaudado en Préstamo:", 50f, yPos + 19f, paint)

        paint.color = COLOR_SUCCESS
        canvas.drawText(moneda.format(grupo.totalAbonado), 440f, yPos + 19f, paint)

        pdfDocument.finishPage(page)
        val fileName = "Reporte_${sanitizarNombreArchivo(grupo.tituloPrestamo)}_${sanitizarNombreArchivo(clienteDui)}_${System.currentTimeMillis()}.pdf"
        guardarEnDescargas(context, fileName, "application/pdf") { pdfDocument.writeTo(it) }
        pdfDocument.close()
        return fileName
    }

    // 3. EXPORTAR TODOS LOS PRÉSTAMOS DEL CLIENTE (CSV CONSOLIDADO)
    fun exportarClienteCompletoCSV(context: Context, summary: ClientePagoSummary): String {
        val sb = StringBuilder("\uFEFF")
        sb.append("REPORTE CONSOLIDADO DE PAGOS POR CLIENTE - PRESTSV\n")
        sb.append("Cliente: \"${summary.clienteNombre}\",DUI: \"${summary.clienteDui}\"\n\n")

        for (grupo in summary.prestamosGrupos) {
            val estado = estadoLegible(grupo.estado)
            sb.append("=== ${grupo.tituloPrestamo.uppercase()} (Monto: $${grupo.montoTotal} | Estado: $estado) ===\n")
            sb.append("Concepto,Monto Pagado ($),Mora ($),Fecha\n")
            for (p in grupo.pagos) {
                sb.append("\"${p.tipoPago}\",${p.montoPagado},${p.moraPagada},\"${formatearFecha(p.fecha)}\"\n")
            }
            sb.append("Subtotal Préstamo:,${grupo.totalAbonado}\n\n")
        }
        sb.append("TOTAL HISTÓRICO ACUMULADO:,${summary.totalPagadoAcumulado}\n")

        val fileName = "Reporte_COMPLETO_${sanitizarNombreArchivo(summary.clienteDui)}_${System.currentTimeMillis()}.csv"
        guardarEnDescargas(context, fileName, "text/csv") {
            it.write(sb.toString().toByteArray(Charsets.UTF_8))
        }
        return fileName
    }

    // 4. EXPORTAR TODOS LOS PRÉSTAMOS DEL CLIENTE (PDF CONSOLIDADO MULTI-PÁGINA)
    fun exportarClienteCompletoPDF(context: Context, summary: ClientePagoSummary): String {
        val moneda = formatoMoneda()
        val pdfDocument = PdfDocument()
        var pageNumber = 1
        var page = pdfDocument.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNumber).create())
        var canvas: Canvas = page.canvas
        val paint = Paint()

        fun dibujarEncabezado(c: Canvas) {
            paint.color = COLOR_PRIMARY
            paint.textSize = 18f
            paint.isFakeBoldText = true
            c.drawText("PrestSV - Historial Consolidado del Cliente", 40f, 45f, paint)

            paint.color = Color.DKGRAY
            paint.textSize = 10f
            paint.isFakeBoldText = false
            c.drawText("Cliente: ${summary.clienteNombre}  |  DUI: ${summary.clienteDui}  |  Pág. $pageNumber", 40f, 63f, paint)

            paint.strokeWidth = 1.2f
            paint.color = COLOR_BORDER
            c.drawLine(40f, 75f, 555f, 75f, paint)
        }

        dibujarEncabezado(canvas)
        var yPos = 98f

        for (grupo in summary.prestamosGrupos) {
            if (yPos > 740f) {
                pdfDocument.finishPage(page)
                pageNumber++
                page = pdfDocument.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNumber).create())
                canvas = page.canvas
                dibujarEncabezado(canvas)
                yPos = 98f
            }

            val estado = estadoLegible(grupo.estado)
            paint.color = COLOR_BG_HEADER
            canvas.drawRect(40f, yPos - 12f, 555f, yPos + 10f, paint)

            paint.color = COLOR_TEXT_DARK
            paint.textSize = 11f
            paint.isFakeBoldText = true
            canvas.drawText("${grupo.tituloPrestamo}  —  Monto: ${moneda.format(grupo.montoTotal)}  ($estado)", 48f, yPos, paint)
            yPos += 22f

            for (pago in grupo.pagos) {
                if (yPos > 750f) {
                    pdfDocument.finishPage(page)
                    pageNumber++
                    page = pdfDocument.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNumber).create())
                    canvas = page.canvas
                    dibujarEncabezado(canvas)
                    yPos = 98f
                }

                paint.color = Color.BLACK
                paint.textSize = 9.5f
                paint.isFakeBoldText = false
                canvas.drawText("• ${pago.tipoPago}  (${formatearFecha(pago.fecha)})", 56f, yPos, paint)

                paint.color = COLOR_SUCCESS
                paint.isFakeBoldText = true
                canvas.drawText("+ ${moneda.format(pago.montoPagado)}", 440f, yPos, paint)
                yPos += 18f
            }
            yPos += 14f
        }

        if (yPos > 740f) {
            pdfDocument.finishPage(page)
            pageNumber++
            page = pdfDocument.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNumber).create())
            canvas = page.canvas
            dibujarEncabezado(canvas)
            yPos = 98f
        }

        paint.color = COLOR_BG_TOTAL
        canvas.drawRect(40f, yPos, 555f, yPos + 32f, paint)

        paint.color = COLOR_PRIMARY
        paint.textSize = 11f
        paint.isFakeBoldText = true
        canvas.drawText("Gran Total Histórico Abonado:", 50f, yPos + 20f, paint)

        paint.color = COLOR_SUCCESS
        canvas.drawText(moneda.format(summary.totalPagadoAcumulado), 440f, yPos + 20f, paint)

        pdfDocument.finishPage(page)
        val fileName = "Reporte_COMPLETO_${sanitizarNombreArchivo(summary.clienteDui)}_${System.currentTimeMillis()}.pdf"
        guardarEnDescargas(context, fileName, "application/pdf") { pdfDocument.writeTo(it) }
        pdfDocument.close()
        return fileName
    }

    // 5. EXPORTAR REPORTE GLOBAL GENERAL DE TODOS LOS CLIENTES (CSV)
    fun exportarCSV(context: Context, pagos: List<PagoHistorialItem>): String {
        val sb = StringBuilder("\uFEFF")
        sb.append("REPORTE GENERAL DE PAGOS - PRESTSV\n")
        sb.append("Fecha de emisión: \"${formatearFecha(Date())}\",Total Registros: ${pagos.size}\n\n")
        sb.append("Fecha Pago,Cliente,DUI,Préstamo,Concepto,Mora Pagada ($),Monto Total Pagado ($)\n")

        var totalGeneral = 0.0
        for (p in pagos) {
            val tituloP = p.tituloPrestamo.ifBlank { "Préstamo" }
            sb.append("\"${formatearFecha(p.fecha)}\",\"${p.clienteNombre}\",\"${p.clienteDui}\",\"$tituloP\",\"${p.tipoPago}\",${p.moraPagada},${p.montoPagado}\n")
            totalGeneral += p.montoPagado
        }
        sb.append("\n,,,,TOTAL GENERAL RECAUDADO:,,\"$totalGeneral\"\n")

        val fileName = "Reporte_General_PrestSV_${System.currentTimeMillis()}.csv"
        guardarEnDescargas(context, fileName, "text/csv") {
            it.write(sb.toString().toByteArray(Charsets.UTF_8))
        }
        return fileName
    }

    // 6. EXPORTAR REPORTE GLOBAL GENERAL DE TODOS LOS CLIENTES (PDF REESTRUCTURADO SIN TRUNCACIÓN)
    fun exportarPDF(context: Context, pagos: List<PagoHistorialItem>): String {
        val moneda = formatoMoneda()
        val pdfDocument = PdfDocument()
        var pageNumber = 1
        var page = pdfDocument.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNumber).create())
        var canvas: Canvas = page.canvas
        val paint = Paint()

        val fechaEmision = formatearFecha(Date())

        fun dibujarHeaderPagina(c: Canvas) {
            paint.color = COLOR_PRIMARY
            paint.textSize = 18f
            paint.isFakeBoldText = true
            c.drawText("PrestSV - Reporte General de Pagos", 40f, 45f, paint)

            paint.color = Color.DKGRAY
            paint.textSize = 9.5f
            paint.isFakeBoldText = false
            c.drawText("Emisión: $fechaEmision  |  Página $pageNumber  |  Total Registros: ${pagos.size}", 40f, 62f, paint)

            paint.color = COLOR_BORDER
            paint.strokeWidth = 1f
            c.drawLine(40f, 72f, 555f, 72f, paint)
        }

        dibujarHeaderPagina(canvas)
        var yPos = 92f
        var totalRecaudado = 0.0

        val clientesGroup = pagos.groupBy { it.clienteDui }

        for ((dui, listaCliente) in clientesGroup) {
            if (yPos > 730f) {
                pdfDocument.finishPage(page)
                pageNumber++
                page = pdfDocument.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNumber).create())
                canvas = page.canvas
                dibujarHeaderPagina(canvas)
                yPos = 92f
            }

            val nombreCliente = listaCliente.firstOrNull()?.clienteNombre ?: "Cliente"

            paint.color = COLOR_PRIMARY
            canvas.drawRect(40f, yPos - 12f, 555f, yPos + 10f, paint)

            paint.color = Color.WHITE
            paint.textSize = 10.5f
            paint.isFakeBoldText = true
            canvas.drawText("CLIENTE: $nombreCliente   (DUI: $dui)", 48f, yPos, paint)
            yPos += 24f

            val prestamosGroup = listaCliente.groupBy { it.prestamoId }

            for ((_, pagosPrestamo) in prestamosGroup) {
                if (yPos > 740f) {
                    pdfDocument.finishPage(page)
                    pageNumber++
                    page = pdfDocument.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNumber).create())
                    canvas = page.canvas
                    dibujarHeaderPagina(canvas)
                    yPos = 92f
                }

                val tituloPrestamo = pagosPrestamo.firstOrNull()?.tituloPrestamo.orEmpty().ifBlank { "Préstamo" }

                paint.color = COLOR_BG_HEADER
                canvas.drawRect(40f, yPos - 10f, 555f, yPos + 8f, paint)

                paint.color = COLOR_TEXT_DARK
                paint.textSize = 10f
                paint.isFakeBoldText = true
                canvas.drawText(tituloPrestamo, 48f, yPos, paint)
                yPos += 18f

                for (pago in pagosPrestamo) {
                    if (yPos > 750f) {
                        pdfDocument.finishPage(page)
                        pageNumber++
                        page = pdfDocument.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNumber).create())
                        canvas = page.canvas
                        dibujarHeaderPagina(canvas)
                        yPos = 92f
                    }

                    paint.color = COLOR_TEXT_SLATE
                    paint.textSize = 9.5f
                    paint.isFakeBoldText = false
                    canvas.drawText(formatearFecha(pago.fecha), 56f, yPos, paint)

                    val conceptoCompleto = if (pago.tipoPago.contains(tituloPrestamo, ignoreCase = true)) {
                        pago.tipoPago
                    } else {
                        "$tituloPrestamo - ${pago.tipoPago}"
                    }
                    canvas.drawText(conceptoCompleto, 180f, yPos, paint)

                    paint.color = COLOR_SUCCESS
                    paint.isFakeBoldText = true
                    canvas.drawText("+ ${moneda.format(pago.montoPagado)}", 440f, yPos, paint)

                    totalRecaudado += pago.montoPagado
                    yPos += 18f
                }
                yPos += 10f
            }
            yPos += 8f
        }

        if (yPos > 740f) {
            pdfDocument.finishPage(page)
            pageNumber++
            page = pdfDocument.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNumber).create())
            canvas = page.canvas
            dibujarHeaderPagina(canvas)
            yPos = 92f
        }

        paint.color = COLOR_BG_TOTAL
        canvas.drawRect(40f, yPos, 555f, yPos + 32f, paint)

        paint.color = COLOR_TEXT_DARK
        paint.textSize = 11f
        paint.isFakeBoldText = true
        canvas.drawText("TOTAL GENERAL RECAUDADO:", 50f, yPos + 20f, paint)

        paint.color = COLOR_SUCCESS
        canvas.drawText(moneda.format(totalRecaudado), 440f, yPos + 20f, paint)

        pdfDocument.finishPage(page)

        val fileName = "Reporte_General_PrestSV_${System.currentTimeMillis()}.pdf"
        guardarEnDescargas(context, fileName, "application/pdf") { pdfDocument.writeTo(it) }
        pdfDocument.close()
        return fileName
    }

    private fun guardarEnDescargas(
        context: Context,
        fileName: String,
        mimeType: String,
        escribir: (OutputStream) -> Unit
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw Exception("No se pudo crear el archivo")
            context.contentResolver.openOutputStream(uri)?.use { escribir(it) }
        } else {
            val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            val file = File(downloadsDir, fileName)
            FileOutputStream(file).use { escribir(it) }
        }
    }
}