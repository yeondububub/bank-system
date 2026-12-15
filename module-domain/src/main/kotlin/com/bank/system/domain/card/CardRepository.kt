package com.bank.system.domain.card

interface CardRepository {
    fun save(card: Card): Card
    fun findById(id: Long): Card?
    fun findByIdWithLock(id: Long): Card?
    fun findAllByOwnerId(ownerId: Long): List<Card>
    fun findByBillingKey(billingKey: String): Card?
}
