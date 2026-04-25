package com.exchange.handler

import com.exchange.client.ValrClient
import com.exchange.repository.PaymentRepository
import com.exchange.router.PaymentRouter
import com.exchange.validation.PaymentValidator
import io.vertx.core.Vertx
import io.vertx.core.json.JsonObject
import io.vertx.ext.web.client.WebClient
import io.vertx.junit5.VertxExtension
import io.vertx.junit5.VertxTestContext
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import java.math.BigDecimal

@ExtendWith(VertxExtension::class)
class QuoteHandlerTest {

    private lateinit var client: WebClient
    private lateinit var valrClient: ValrClient
    private var port: Int = 0

    @BeforeEach
    fun setUp(vertx: Vertx, testContext: VertxTestContext) {
        valrClient = mock()
        val repository = PaymentRepository()
        val validator = PaymentValidator()
        val quoteHandler = QuoteHandler(valrClient, repository)
        val paymentHandler = PaymentHandler(repository, validator)
        val router = PaymentRouter.create(vertx, quoteHandler, paymentHandler)

        client = WebClient.create(vertx)

        vertx.createHttpServer()
            .requestHandler(router)
            .listen(0)
            .onComplete(testContext.succeeding { server ->
                port = server.actualPort()
                client = WebClient.create(vertx)
                testContext.completeNow()
            })
    }

    @Test
    fun `should not crash on price divide calculation`(vertx: Vertx, testContext: VertxTestContext) {
        // 1000 / 45 - should produce repeating decimal
        whenever(valrClient.getMarketPrice("ETHZAR")).thenReturn(BigDecimal("45"))

        client.post(port, "localhost", "/quotes")
            .sendJsonObject(
                JsonObject()
                    .put("currencyPair", "ETHZAR")
                    .put("payAmount", "1000.00")
                    .put("side", "BUY")
            )
            .onComplete(testContext.succeeding { response ->
                testContext.verify {

                    assertThat(response.statusCode()).isEqualTo(201)
                }
                testContext.completeNow()
            })
    }

    @Test
    fun `should return 400 for missing currency pair`(vertx: Vertx, testContext: VertxTestContext) {
        whenever(valrClient.getMarketPrice("ETHZAR")).thenReturn(BigDecimal("40000"))

        client.post(port, "localhost", "/quotes")
            .sendJsonObject(
                JsonObject()
                    // .put("currencyPair", "ETHZAR")
                    .put("payAmount", "40000.00")
                    .put("side", "BUY")
            )
            .onComplete(testContext.succeeding { response ->
                testContext.verify {
                    assertThat(response.statusCode()).isEqualTo(400)
                    assertThat(response.bodyAsJsonObject().getString("error")).isEqualTo("currency pair is required")
                }
                testContext.completeNow()
            })
    }

}
