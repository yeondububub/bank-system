package com.bank.system.infra.card

import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface CardJpaRepository : JpaRepository<CardJpaEntity, Long> {
    fun findAllByOwnerId(ownerId: Long): List<CardJpaEntity>

    fun findByBillingKey(billingKey: String): CardJpaEntity?

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM CardJpaEntity c WHERE c.id = :id")
    fun findByIdWithLock(@Param("id") id: Long): CardJpaEntity?
}
