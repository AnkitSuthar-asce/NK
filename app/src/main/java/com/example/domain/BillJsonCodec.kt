package com.example.domain

import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.util.UUID

object BillJsonCodec {

    private const val FORMAT_VERSION = 1

    fun encode(bill: Bill): String {
        val root = JSONObject()
        root.put("version", FORMAT_VERSION)
        root.put("id", bill.id)
        root.put("clientName", bill.clientName)
        root.put("date", bill.date)
        root.put("location", bill.location)
        root.put("createdAt", bill.createdAt)
        root.put("updatedAt", bill.updatedAt)

        val rowsArr = JSONArray()
        for (row in bill.rows) {
            val obj = JSONObject()
            obj.put("id", row.id)
            obj.put("isHeading", row.isHeading)
            obj.put("description", row.description)
            obj.put("sizeText", row.sizeText)
            obj.put("qty", row.qty.toPlainString())
            if (row.unitOverride != null) obj.put("unitOverride", row.unitOverride.name)
            if (row.rate != null) obj.put("rate", row.rate.toPlainString())
            obj.put("isRateOverridden", row.isRateOverridden)
            obj.put("isSubSize", row.isSubSize)
            if (row.rawSourceLine != null) obj.put("rawSourceLine", row.rawSourceLine)
            obj.put("isFlagged", row.isFlagged)
            if (row.flagReason != null) obj.put("flagReason", row.flagReason)
            rowsArr.put(obj)
        }
        root.put("rows", rowsArr)
        return root.toString()
    }

    fun decode(json: String): Bill? {
        return try {
            val root = JSONObject(json)
            val rowsArr = root.optJSONArray("rows") ?: JSONArray()
            val rows = mutableListOf<BillRow>()
            for (i in 0 until rowsArr.length()) {
                val obj = rowsArr.getJSONObject(i)
                val unitStr = if (obj.has("unitOverride") && !obj.isNull("unitOverride")) {
                    obj.getString("unitOverride")
                } else null
                val rateStr = if (obj.has("rate") && !obj.isNull("rate")) {
                    obj.getString("rate")
                } else null
                rows.add(
                    BillRow(
                        id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                        isHeading = obj.optBoolean("isHeading", false),
                        description = obj.optString("description", ""),
                        sizeText = obj.optString("sizeText", ""),
                        qty = obj.optString("qty", "1").toBigDecimalOrNull() ?: BigDecimal.ONE,
                        unitOverride = unitStr?.let { runCatching { MeasureUnit.valueOf(it) }.getOrNull() },
                        rate = rateStr?.toBigDecimalOrNull(),
                        isRateOverridden = obj.optBoolean("isRateOverridden", false),
                        isSubSize = obj.optBoolean("isSubSize", false),
                        rawSourceLine = if (obj.has("rawSourceLine") && !obj.isNull("rawSourceLine")) obj.getString("rawSourceLine") else null,
                        isFlagged = obj.optBoolean("isFlagged", false),
                        flagReason = if (obj.has("flagReason") && !obj.isNull("flagReason")) obj.getString("flagReason") else null
                    )
                )
            }
            Bill(
                id = root.optString("id").ifBlank { UUID.randomUUID().toString() },
                clientName = root.optString("clientName", ""),
                date = root.optString("date", ""),
                location = root.optString("location", ""),
                rows = rows,
                createdAt = root.optLong("createdAt", System.currentTimeMillis()),
                updatedAt = root.optLong("updatedAt", System.currentTimeMillis())
            )
        } catch (_: Exception) {
            null
        }
    }
}
