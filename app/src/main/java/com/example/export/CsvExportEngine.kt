package com.example.export

import android.content.Context
import com.example.data.model.Product
import com.example.data.model.ProductVariant
import com.example.data.model.VariantType
import java.io.File
import java.io.FileOutputStream

object CsvExportEngine {

    private fun escapeCsv(value: String): String {
        val needsQuotes = value.contains(",") || value.contains("\"") || value.contains("\n")
        val escaped = value.replace("\"", "\"\"")
        return if (needsQuotes) "\"$escaped\"" else escaped
    }

    fun exportProductsCsv(context: Context, products: List<Product>): File {
        val sb = StringBuilder()
        sb.appendLine("Name,Code,Category,SaleRate,PurchaseRate,StockQty,MinStockQty,VariantType,Variants,Active")
        products.forEach { p ->
            val variantsSummary = p.variants.joinToString(";") { v ->
                "${v.label}|${v.saleRate}|${v.purchaseRate}|${v.stockQty}"
            }
            sb.appendLine(
                listOf(
                    escapeCsv(p.name),
                    escapeCsv(p.code),
                    escapeCsv(p.category),
                    p.saleRate.toString(),
                    p.purchaseRate.toString(),
                    p.stockQty.toString(),
                    p.minStockQty.toString(),
                    p.variantType.name,
                    escapeCsv(variantsSummary),
                    p.active.toString()
                ).joinToString(",")
            )
        }
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "Products_Export_${System.currentTimeMillis()}.csv")
        FileOutputStream(file).use { it.write(sb.toString().toByteArray(Charsets.UTF_8)) }
        return file
    }

    fun parseProductsCsv(csvText: String): List<Product> {
        val lines = csvText.lines().filter { it.isNotBlank() }
        if (lines.isEmpty()) return emptyList()
        val startIdx = if (lines.first().lowercase().contains("name")) 1 else 0
        val result = mutableListOf<Product>()
        for (i in startIdx until lines.size) {
            val cols = parseCsvLine(lines[i])
            if (cols.isEmpty() || cols[0].isBlank()) continue
            val name = cols.getOrNull(0)?.trim() ?: continue
            val code = cols.getOrNull(1)?.trim() ?: ""
            val category = cols.getOrNull(2)?.trim() ?: ""
            val saleRate = cols.getOrNull(3)?.trim()?.toDoubleOrNull() ?: 0.0
            val purchaseRate = cols.getOrNull(4)?.trim()?.toDoubleOrNull() ?: 0.0
            val stockQty = cols.getOrNull(5)?.trim()?.toDoubleOrNull() ?: 0.0
            val minStock = cols.getOrNull(6)?.trim()?.toDoubleOrNull() ?: 5.0
            val varTypeStr = cols.getOrNull(7)?.trim() ?: VariantType.NONE.name
            val variantType = enumValues<VariantType>().firstOrNull { it.name == varTypeStr } ?: VariantType.NONE
            val variantsRaw = cols.getOrNull(8)?.trim() ?: ""
            val variants = if (variantType != VariantType.NONE && variantsRaw.isNotBlank()) {
                variantsRaw.split(";").mapIndexedNotNull { idx, seg ->
                    val parts = seg.split("|")
                    val label = parts.getOrNull(0)?.trim().orEmpty()
                    if (label.isBlank()) null
                    else ProductVariant(
                        id = "v_${i}_$idx",
                        label = label,
                        saleRate = parts.getOrNull(1)?.toDoubleOrNull() ?: saleRate,
                        purchaseRate = parts.getOrNull(2)?.toDoubleOrNull() ?: purchaseRate,
                        stockQty = parts.getOrNull(3)?.toDoubleOrNull() ?: 0.0
                    )
                }
            } else emptyList()
            val active = cols.getOrNull(9)?.trim()?.toBooleanStrictOrNull() ?: true
            result += Product(
                name = name,
                code = code,
                category = category,
                saleRate = saleRate,
                purchaseRate = purchaseRate,
                stockQty = stockQty,
                minStockQty = minStock,
                variantType = variantType,
                variants = variants,
                active = active
            )
        }
        return result
    }

    fun exportTableCsv(context: Context, filePrefix: String, headers: List<String>, rows: List<List<String>>): File {
        val sb = StringBuilder()
        sb.appendLine(headers.joinToString(",") { escapeCsv(it) })
        rows.forEach { r -> sb.appendLine(r.joinToString(",") { escapeCsv(it) }) }
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "${filePrefix}_${System.currentTimeMillis()}.csv")
        FileOutputStream(file).use { it.write(sb.toString().toByteArray(Charsets.UTF_8)) }
        return file
    }

    private fun parseCsvLine(line: String): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            if (ch == '"') {
                if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                    cur.append('"')
                    i++
                } else {
                    inQuotes = !inQuotes
                }
            } else if (ch == ',' && !inQuotes) {
                out.add(cur.toString())
                cur.clear()
            } else {
                cur.append(ch)
            }
            i++
        }
        out.add(cur.toString())
        return out
    }
}
