package com.example.data.local

import com.example.domain.Bill
import com.example.domain.BillJsonCodec
import com.example.domain.BillSummary
import com.example.domain.SizeCalculator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.math.BigDecimal

class BillRepository(private val billDao: BillDao) {

    val allBillSummaries: Flow<List<BillSummary>> = billDao.observeAllBills().map { entities ->
        entities.map { entity ->
            BillSummary(
                id = entity.id,
                clientName = entity.clientName,
                date = entity.date,
                location = entity.location,
                itemCount = entity.itemCount,
                totalAmount = entity.totalAmount.toBigDecimalOrNull() ?: BigDecimal.ZERO,
                updatedAt = entity.updatedAt
            )
        }
    }

    suspend fun getBill(id: String): Bill? {
        val entity = billDao.getBillById(id) ?: return null
        return BillJsonCodec.decode(entity.rowsJson)?.copy(
            id = entity.id,
            clientName = entity.clientName,
            date = entity.date,
            location = entity.location,
            createdAt = entity.createdAt,
            updatedAt = entity.updatedAt
        )
    }

    suspend fun saveBill(bill: Bill) {
        val computed = SizeCalculator.computeBill(bill)
        val now = System.currentTimeMillis()
        val updated = bill.copy(updatedAt = now)
        val entity = BillEntity(
            id = updated.id,
            clientName = updated.clientName,
            date = updated.date,
            location = updated.location,
            itemCount = computed.itemCount,
            totalAmount = computed.totalAmount.toPlainString(),
            rowsJson = BillJsonCodec.encode(updated),
            createdAt = updated.createdAt,
            updatedAt = now
        )
        billDao.upsertBill(entity)
    }

    suspend fun deleteBill(id: String) {
        billDao.deleteBillById(id)
    }
}
