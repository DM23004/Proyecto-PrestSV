package com.ues.prestsv.inicio

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.ues.prestsv.R

class DonutChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var porcentajeAlDia: Float = 0f
    private var porcentajeMora: Float = 0f

    private val colorVerde = Color.parseColor("#22C55E")
    private val colorRojo = Color.parseColor("#EF4444")
    private val colorVacio = ContextCompat.getColor(context, R.color.card_stroke)

    private val paintAlDia = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 26f
        color = colorVerde
        strokeCap = Paint.Cap.ROUND
    }

    private val paintMora = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 26f
        color = colorRojo
        strokeCap = Paint.Cap.ROUND
    }

    private val paintTextPercent = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.text_primary)
        textSize = 40f
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    private val paintTextLabel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.text_secondary)
        textSize = 24f
        textAlign = Paint.Align.CENTER
    }

    private val rectF = RectF()

    fun setPorcentajes(alDia: Float, mora: Float) {
        this.porcentajeAlDia = alDia
        this.porcentajeMora = mora
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        // Actualizar colores dinámicos en cada dibujado por si cambia el tema
        paintTextPercent.color = ContextCompat.getColor(context, R.color.text_primary)
        paintTextLabel.color = ContextCompat.getColor(context, R.color.text_secondary)

        val width = width.toFloat()
        val height = height.toFloat()
        val padding = 20f
        rectF.set(padding, padding, width - padding, height - padding)

        val total = porcentajeAlDia + porcentajeMora
        val centerX = width / 2f
        val centerY = height / 2f

        // --- SI NO HAY DATOS ---
        if (total == 0f) {
            paintAlDia.color = colorVacio
            canvas.drawArc(rectF, 0f, 360f, false, paintAlDia)
            paintAlDia.color = colorVerde // Reset color

            canvas.drawText("0%", centerX, centerY - 2f, paintTextPercent)
            canvas.drawText("Sin datos", centerX, centerY + 30f, paintTextLabel)
            return
        }

        // --- SI HAY DATOS ---
        val sweepAlDia = (porcentajeAlDia / total) * 360f
        val sweepMora = (porcentajeMora / total) * 360f

        canvas.drawArc(rectF, -90f, sweepAlDia, false, paintAlDia)
        canvas.drawArc(rectF, -90f + sweepAlDia, sweepMora, false, paintMora)

        canvas.drawText("${porcentajeAlDia.toInt()}%", centerX, centerY - 2f, paintTextPercent)
        canvas.drawText("Al día", centerX, centerY + 30f, paintTextLabel)
    }
}