package com.exchange.handler

import com.exchange.client.ValrClient
import com.exchange.model.ApiResponse
import com.exchange.model.Quote
import com.exchange.repository.PaymentRepository
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.SerializationFeature
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule
import com.fasterxml.jackson.module.kotlin.registerKotlinModule
import io.vertx.ext.web.RoutingContext
import org.slf4j.LoggerFactory
import java.math.BigDecimal
import java.math.RoundingMode

class QuoteHandler(
    private val valrClient: ValrClient,
    private val repository: PaymentRepository
) {

    private val logger = LoggerFactory.getLogger(QuoteHandler::class.java)
    private val objectMapper = ObjectMapper()
        .registerKotlinModule()
        .registerModule(JavaTimeModule())
        .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)

    private val brokerageFeePercent = BigDecimal("0.015") // 1.5% fee

    fun createQuote(ctx: RoutingContext) {
        try {
            val body = ctx.body().asJsonObject()
            val currencyPair = requireNotNull<String>(body.getString("currencyPair")) { "currency pair is required" }
            val payAmount = BigDecimal(requireNotNull<String>(body.getString("payAmount")) { "pay amount is required" })
            val side = requireNotNull<String>(body.getString("side")) { "side is required" }

            val marketPrice = valrClient.getMarketPrice(currencyPair)

            val fee: BigDecimal
            val receiveAmount: BigDecimal

            when (side.uppercase()) {
                "BUY" -> {
                    fee = payAmount.multiply(brokerageFeePercent).setScale(4, RoundingMode.HALF_UP)
                    receiveAmount = payAmount.subtract(fee).divide(marketPrice, 18, RoundingMode.HALF_DOWN)
                }

                "SELL" -> {
                    fee = payAmount.multiply(brokerageFeePercent).setScale(18, RoundingMode.HALF_UP)
                    receiveAmount = payAmount.subtract(fee).multiply(marketPrice).setScale(4, RoundingMode.HALF_DOWN)
                }

                else -> throw IllegalArgumentException("invalid side '$side', must be BUY or SELL")
            }

            val quote = Quote(
                currencyPair = currencyPair,
                price = marketPrice,
                payAmount = payAmount,
                receiveAmount = receiveAmount,
                fee = fee,
                side = side
            )

            repository.saveQuote(quote)

            logger.info("Created quote {} for {} {}", quote.id, currencyPair, payAmount)

            ctx.response()
                .setStatusCode(201)
                .putHeader("Content-Type", "application/json")
                .end(objectMapper.writeValueAsString(ApiResponse.ok(quote)))

        } catch (e: IllegalArgumentException) {
            logger.warn("Invalid request: {}", e.message)
            ctx.response()
                .setStatusCode(400)
                .putHeader("Content-Type", "application/json")
                .end(objectMapper.writeValueAsString(ApiResponse.error<Nothing>(e.message ?: "Invalid request input")))
        } catch (e: Exception) {
            logger.error("Failed to create quote", e)
            ctx.response()
                .setStatusCode(500)
                .putHeader("Content-Type", "application/json")
                .end(objectMapper.writeValueAsString(ApiResponse.error<Nothing>("Failed to create quote")))
        }
    }

}
