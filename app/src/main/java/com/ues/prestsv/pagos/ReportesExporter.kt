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

    private val formatoMoneda = NumberFormat.getCurrencyInstance(Locale.US)
    private val sdfFecha = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())

    // 1. EXPORTAR UN SOLO PRÉSTAMO (CSV)
    fun exportarPrestamoCSV(context: Context, clienteNombre: String, clienteDui: String, grupo: PrestamoHistorialGroup): String {
        val sb = StringBuilder()
        sb.append("REPORTE DE CRÉDITO INDIVIDUAL - PRESTSV\n")
        sb.append("Cliente: \"$clienteNombre\",DUI: \"$clienteDui\"\n")
        sb.append("Crédito: \"${grupo.tituloPrestamo}\",Monto Total: ${grupo.montoTotal},Estado: \"${grupo.estado}\"\n\n")
        sb.append("Concepto,Monto Pagado ($),Mora Incluida ($),Fecha Pago\n")

        for (p in grupo.pagos) {
            sb.append("\"${p.tipoPago}\",${p.montoPagado},${p.moraPagada},\"${sdfFecha.format(p.fecha)}\"\n")
        }
        sb.append("\n,TOTAL RECAUDADO EN PRÉSTAMO:,${grupo.totalAbonado}\n")

        val fileName = "Reporte_${grupo.tituloPrestamo.replace(" ", "_")}_${clienteDui}_${System.currentTimeMillis()}.csv"
        guardarEnDescargas(context, fileName, "text/csv") { it.write(sb.toString().toByteArray(Charsets.UTF_8)) }
        return fileName
    }

    // 2. EXPORTAR UN SOLO PRÉSTAMO (PDF)
    fun exportarPrestamoPDF(context: Context, clienteNombre: String, clienteDui: String, grupo: PrestamoHistorialGroup): String {
        val pdfDocument = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
        val page = pdfDocument.startPage(pageInfo)
        val canvas: Canvas = page.canvas
        val paint = Paint()

        paint.color = Color.parseColor("#1E3A8A")
        paint.textSize = 18f
        paint.isFakeBoldText = true
        canvas.drawText("PrestSV - Reporte de ${grupo.tituloPrestamo}", 40f, 45f, paint)

        paint.color = Color.DKGRAY
        paint.textSize = 10f
        paint.isFakeBoldText = false
        canvas.drawText("Cliente: $clienteNombre  |  DUI: $clienteDui", 40f, 63f, paint)
        canvas.drawText("Monto Crédito: ${formatoMoneda.format(grupo.montoTotal)}  |  Estado: ${grupo.estado}", 40f, 78f, paint)

        paint.color = Color.parseColor("#F1F5F9")
        canvas.drawRect(40f, 92f, 555f, 112f, paint)

        paint.color = Color.parseColor("#1E3A8A")
        paint.textSize = 10f
        paint.isFakeBoldText = true
        canvas.drawText("CONCEPTO", 48f, 106f, paint)
        canvas.drawText("FECHA Y HORA", 260f, 106f, paint)
        canvas.drawText("MONTO PAGADO", 440f, 106f, paint)

        paint.color = Color.parseColor("#CBD5E1")
        paint.strokeWidth = 1f
        canvas.drawLine(40f, 112f, 555f, 112f, paint)

        var yPos = 132f
        for (pago in grupo.pagos) {
            if (yPos > 760f) break
            paint.color = Color.parseColor("#0F172A")
            paint.textSize = 10f
            paint.isFakeBoldText = true
            canvas.drawText(pago.tipoPago, 48f, yPos, paint)

            paint.isFakeBoldText = false
            paint.color = Color.GRAY
            canvas.drawText(sdfFecha.format(pago.fecha), 260f, yPos, paint)

            paint.isFakeBoldText = true
            paint.color = Color.parseColor("#059669")
            canvas.drawText("+ ${formatoMoneda.format(pago.montoPagado)}", 440f, yPos, paint)

            yPos += 24f
        }

        paint.color = Color.parseColor("#E2E8F0")
        canvas.drawRect(40f, yPos, 555f, yPos + 30f, paint)

        paint.color = Color.parseColor("#0F172A")
        paint.textSize = 11f
        paint.isFakeBoldText = true
        canvas.drawText("Total Recaudado en Préstamo:", 50f, yPos + 19f, paint)

        paint.color = Color.parseColor("#059669")
        canvas.drawText(formatoMoneda.format(grupo.totalAbonado), 440f, yPos + 19f, paint)

        pdfDocument.finishPage(page)
        val fileName = "Reporte_${grupo.tituloPrestamo.replace(" ", "_")}_${clienteDui}_${System.currentTimeMillis()}.pdf"
        guardarEnDescargas(context, fileName, "application/pdf") { pdfDocument.writeTo(it) }
        pdfDocument.close()
        return fileName
    }

    // 3. EXPORTAR TODOS LOS PRÉSTAMOS DEL CLIENTE (CSV CONSOLIDADO)
    fun exportarClienteCompletoCSV(context: Context, summary: ClientePagoSummary): String {
        val sb = StringBuilder()
        sb.append("REPORTE CONSOLIDADO DE PAGOS POR CLIENTE - PRESTSV\n")
        sb.append("Cliente: \"${summary.clienteNombre}\",DUI: \"${summary.clienteDui}\"\n\n")

        for (grupo in summary.prestamosGrupos) {
            sb.append("=== ${grupo.tituloPrestamo.uppercase()} (Monto: $${grupo.montoTotal} - Estado: ${grupo.estado}) ===\n")
            sb.append("Concepto,Monto Pagado ($),Mora ($),Fecha\n")
            for (p in grupo.pagos) {
                sb.append("\"${p.tipoPago}\",${p.montoPagado},${p.moraPagada},\"${sdfFecha.format(p.fecha)}\"\n")
            }
            sb.append("Subtotal Préstamo:,${grupo.totalAbonado}\n\n")
        }
        sb.append("TOTAL HISTÓRICO ACUMULADO:,${summary.totalPagadoAcumulado}\n")

        val fileName = "Reporte_COMPLETO_${summary.clienteDui}_${System.currentTimeMillis()}.csv"
        guardarEnDescargas(context, fileName, "text/csv") { it.write(sb.toString().toByteArray(Charsets.UTF_8)) }
        return fileName
    }

    // 4. EXPORTAR TODOS LOS PRÉSTAMOS DEL CLIENTE (PDF CONSOLIDADO)
    fun exportarClienteCompletoPDF(context: Context, summary: ClientePagoSummary): String {
        val pdfDocument = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
        val page = pdfDocument.startPage(pageInfo)
        val canvas: Canvas = page.canvas
        val paint = Paint()

        paint.color = Color.parseColor("#1E3A8A")
        paint.textSize = 18f
        paint.isFakeBoldText = true
        canvas.drawText("PrestSV - Historial Consolidado del Cliente", 40f, 45f, paint)

        paint.color = Color.DKGRAY
        paint.textSize = 10f
        paint.isFakeBoldText = false
        canvas.drawText("Cliente: ${summary.clienteNombre}  |  DUI: ${summary.clienteDui}", 40f, 63f, paint)

        paint.strokeWidth = 1.2f
        paint.color = Color.parseColor("#CBD5E1")
        canvas.drawLine(40f, 75f, 555f, 75f, paint)

        var yPos = 98f
        for (grupo in summary.prestamosGrupos) {
            if (yPos > 740f) break

            paint.color = Color.parseColor("#F1F5F9")
            canvas.drawRect(40f, yPos - 12f, 555f, yPos + 10f, paint)

            paint.color = Color.parseColor("#0F172A")
            paint.textSize = 11f
            paint.isFakeBoldText = true
            canvas.drawText("${grupo.tituloPrestamo}  —  Monto: ${formatoMoneda.format(grupo.montoTotal)}  (${grupo.estado})", 48f, yPos, paint)
            yPos += 22f

            for (pago in grupo.pagos) {
                if (yPos > 750f) break
                paint.color = Color.BLACK
                paint.textSize = 9.5f
                paint.isFakeBoldText = false
                canvas.drawText("• ${pago.tipoPago}  (${sdfFecha.format(pago.fecha)})", 56f, yPos, paint)

                paint.color = Color.parseColor("#059669")
                paint.isFakeBoldText = true
                canvas.drawText("+ ${formatoMoneda.format(pago.montoPagado)}", 440f, yPos, paint)
                yPos += 18f
            }
            yPos += 14f
        }

        paint.color = Color.parseColor("#E2E8F0")
        canvas.drawRect(40f, yPos, 555f, yPos + 32f, paint)

        paint.color = Color.parseColor("#1E3A8A")
        paint.textSize = 11f
        paint.isFakeBoldText = true
        canvas.drawText("Gran Total Histórico Abonado:", 50f, yPos + 20f, paint)

        paint.color = Color.parseColor("#059669")
        canvas.drawText(formatoMoneda.format(summary.totalPagadoAcumulado), 440f, yPos + 20f, paint)

        pdfDocument.finishPage(page)
        val fileName = "Reporte_COMPLETO_${summary.clienteDui}_${System.currentTimeMillis()}.pdf"
        guardarEnDescargas(context, fileName, "application/pdf") { pdfDocument.writeTo(it) }
        pdfDocument.close()
        return fileName
    }

    // 5. EXPORTAR REPORTE GLOBAL GENERAL DE TODOS LOS CLIENTES (CSV)
    fun exportarCSV(context: Context, pagos: List<PagoHistorialItem>): String {
        val sb = StringBuilder()
        sb.append("REPORTE GENERAL DE PAGOS - PRESTSV\n")
        sb.append("Fecha de emisión: \"${sdfFecha.format(Date())}\",Total Registros: ${pagos.size}\n\n")
        sb.append("Fecha Pago,Cliente,DUI,Préstamo,Concepto,Mora Pagada ($),Monto Total Pagado ($)\n")

        var totalGeneral = 0.0
        for (p in pagos) {
            val tituloP = if (p.tituloPrestamo.isNotBlank()) p.tituloPrestamo else "Préstamo"
            sb.append("\"${sdfFecha.format(p.fecha)}\",\"${p.clienteNombre}\",\"${p.clienteDui}\",\"$tituloP\",\"${p.tipoPago}\",${p.moraPagada},${p.montoPagado}\n")
            totalGeneral += p.montoPagado
        }
        sb.append("\n,,,,TOTAL GENERAL RECAUDADO:,,\"$totalGeneral\"\n")

        val fileName = "Reporte_General_PrestSV_${System.currentTimeMillis()}.csv"
        guardarEnDescargas(context, fileName, "text/csv") { it.write(sb.toString().toByteArray(Charsets.UTF_8)) }
        return fileName
    }

    // 6. EXPORTAR REPORTE GLOBAL GENERAL DE TODOS LOS CLIENTES (PDF REESTRUCTURADO SIN TRUNCACIÓN)
    fun exportarPDF(context: Context, pagos: List<PagoHistorialItem>): String {
        val pdfDocument = PdfDocument()
        var pageNumber = 1
        var page = pdfDocument.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNumber).create())
        var canvas: Canvas = page.canvas
        val paint = Paint()

        val fechaEmision = sdfFecha.format(Date())

        fun dibujarHeaderPagina(c: Canvas) {
            paint.color = Color.parseColor("#1E3A8A")
            paint.textSize = 18f
            paint.isFakeBoldText = true
            c.drawText("PrestSV - Reporte General de Pagos", 40f, 45f, paint)

            paint.color = Color.DKGRAY
            paint.textSize = 9.5f
            paint.isFakeBoldText = false
            c.drawText("Emisión: $fechaEmision  |  Página $pageNumber  |  Total Registros: ${pagos.size}", 40f, 62f, paint)

            paint.color = Color.parseColor("#CBD5E1")
            paint.strokeWidth = 1f
            c.drawLine(40f, 72f, 555f, 72f, paint)
        }

        dibujarHeaderPagina(canvas)
        var yPos = 92f
        var totalRecaudado = 0.0

        // Agrupar pagos por Cliente y Préstamo para visualización ordenada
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

            // Banner principal del Cliente (Nombre completo sin recortar)
            paint.color = Color.parseColor("#1E3A8A")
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

                val tituloPrestamo = pagosPrestamo.firstOrNull()?.tituloPrestamo.takeIf { !it.isNullOrEmpty() } ?: "Préstamo"

                // Sub-encabezado identificador del Préstamo
                paint.color = Color.parseColor("#F1F5F9")
                canvas.drawRect(40f, yPos - 10f, 555f, yPos + 8f, paint)

                paint.color = Color.parseColor("#0F172A")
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

                    paint.color = Color.parseColor("#334155")
                    paint.textSize = 9.5f
                    paint.isFakeBoldText = false
                    canvas.drawText(SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(pago.fecha), 56f, yPos, paint)

                    val conceptoCompleto = if (pago.tipoPago.contains(tituloPrestamo, ignoreCase = true)) {
                        pago.tipoPago
                    } else {
                        "$tituloPrestamo - ${pago.tipoPago}"
                    }
                    canvas.drawText(conceptoCompleto, 180f, yPos, paint)

                    paint.color = Color.parseColor("#059669")
                    paint.isFakeBoldText = true
                    canvas.drawText("+ ${formatoMoneda.format(pago.montoPagado)}", 440f, yPos, paint)

                    totalRecaudado += pago.montoPagado
                    yPos += 18f
                }
                yPos += 10f
            }
            yPos += 8f
        }

        // Cierre de Gran Total
        if (yPos > 740f) {
            pdfDocument.finishPage(page)
            pageNumber++
            page = pdfDocument.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNumber).create())
            canvas = page.canvas
            dibujarHeaderPagina(canvas)
            yPos = 92f
        }

        paint.color = Color.parseColor("#E2E8F0")
        canvas.drawRect(40f, yPos, 555f, yPos + 32f, paint)

        paint.color = Color.parseColor("#0F172A")
        paint.textSize = 11f
        paint.isFakeBoldText = true
        canvas.drawText("TOTAL GENERAL RECAUDADO:", 50f, yPos + 20f, paint)

        paint.color = Color.parseColor("#059669")
        canvas.drawText(formatoMoneda.format(totalRecaudado), 440f, yPos + 20f, paint)

        pdfDocument.finishPage(page)

        val fileName = "Reporte_General_PrestSV_${System.currentTimeMillis()}.pdf"
        guardarEnDescargas(context, fileName, "application/pdf") { pdfDocument.writeTo(it) }
        pdfDocument.close()
        return fileName
    }

    private fun guardarEnDescargas(context: Context, fileName: String, mimeType: String, escribir: (OutputStream) -> Unit) {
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