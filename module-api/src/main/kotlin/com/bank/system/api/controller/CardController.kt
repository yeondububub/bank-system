package com.bank.system.api.controller

import com.bank.system.api.application.CardService
import com.bank.system.api.dto.CardResponse
import com.bank.system.api.dto.RegisterCardRequest
import com.bank.system.api.security.AuthenticatedUser
import com.bank.system.api.security.LoginUser
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/v1/cards")
class CardController(
    private val cardService: CardService
) {

    @PostMapping
    fun registerCard(
        @Valid @RequestBody request: RegisterCardRequest,
        @LoginUser loginUser: AuthenticatedUser
    ): ResponseEntity<CardResponse> {
        val card = cardService.registerCard(
            ownerId = loginUser.userId,
            rawCardNumber = request.cardNumber,
            cardCompany = request.cardCompany,
            cardType = request.cardType,
            expiryYear = request.expiryYear,
            expiryMonth = request.expiryMonth,
            creditLimit = request.creditLimit
        )
        return ResponseEntity
            .status(HttpStatus.CREATED)
            .body(CardResponse.from(card))
    }

    @GetMapping("/me")
    fun getMyCards(
        @LoginUser loginUser: AuthenticatedUser
    ): ResponseEntity<List<CardResponse>> {
        val cards = cardService.getActiveCards(loginUser.userId)
            .map { CardResponse.from(it) }
        return ResponseEntity.ok(cards)
    }

    @DeleteMapping("/{cardId}")
    fun deleteCard(
        @PathVariable cardId: Long,
        @LoginUser loginUser: AuthenticatedUser
    ): ResponseEntity<Void> {
        cardService.deleteCard(
            cardId = cardId,
            requesterId = loginUser.userId,
            isAdmin = loginUser.isAdmin()
        )
        return ResponseEntity.noContent().build()
    }
}
