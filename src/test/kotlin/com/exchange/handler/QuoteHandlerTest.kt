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

    @Test
    fun `should create quote for valid buy request`(vertx: Vertx, testContext: VertxTestContext) {
        val currencyPair = "ETHZAR"
        val cryptoPrice = BigDecimal("40000")
        val payAmount = "40000.00"
        whenever(valrClient.getMarketPrice(currencyPair)).thenReturn(cryptoPrice)

        client.post(port, "localhost", "/quotes")
            .sendJsonObject(
                JsonObject()
                    .put("currencyPair", currencyPair)
                    .put("payAmount", payAmount)
                    .put("payCurrency", "ZAR")
                    .put("side", "BUY")
            )
            .onComplete(testContext.succeeding { response ->
                testContext.verify {
                    val data = response.bodyAsJsonObject().getJsonObject("data")
                    println(data)
                    assertThat(response.statusCode()).isEqualTo(201)
                    assertThat(data.getString("id")).isNotNull()
                    assertThat(data.getString("currencyPair")).isEqualTo(currencyPair)
                    assertThat(data.getString("createdAt")).isNotNull()
                    assertThat(data.getString("expiresAt")).isNotNull()
                    assertThat(BigDecimal(data.getValue("price").toString())).isEqualByComparingTo(cryptoPrice)
                    assertThat(BigDecimal(data.getString("payAmount"))).isEqualByComparingTo(BigDecimal(payAmount))
                    assertThat(
                        BigDecimal(
                            data.getValue("fee").toString()
                        )
                    ).isEqualByComparingTo(BigDecimal("600")) // 40000 * 0.015 = 600

                    assertThat(
                        BigDecimal(
                            data.getValue("receiveAmount").toString()
                        )
                    ).isEqualByComparingTo(BigDecimal("0.985")) // (40000 - 600) / 40000 = 39400 / 40000 = 0.985

                }
                testContext.completeNow()
            })
    }

    @Test
    fun `should create quote for sell request`(vertx: Vertx, testContext: VertxTestContext) {
        val currencyPair = "ETHZAR"
        val cryptoPrice = BigDecimal("40000")
        val payAmount = "1.00"
        whenever(valrClient.getMarketPrice(currencyPair)).thenReturn(cryptoPrice)

        client.post(port, "localhost", "/quotes")
            .sendJsonObject(
                JsonObject()
                    .put("currencyPair", currencyPair)
                    .put("payAmount", payAmount)
                    .put("payCurrency", "ETH")
                    .put("side", "SELL")
            )
            .onComplete(testContext.succeeding { response ->
                testContext.verify {
                    val data = response.bodyAsJsonObject().getJsonObject("data")
                    assertThat(response.statusCode()).isEqualTo(201)
                    assertThat(data.getString("id")).isNotNull()
                    assertThat(data.getString("currencyPair")).isEqualTo(currencyPair)
                    assertThat(data.getString("createdAt")).isNotNull()
                    assertThat(data.getString("expiresAt")).isNotNull()
                    assertThat(BigDecimal(data.getValue("price").toString())).isEqualByComparingTo(cryptoPrice)
                    assertThat(BigDecimal(data.getValue("payAmount").toString())).isEqualByComparingTo(
                        BigDecimal(
                            payAmount
                        )
                    )
                    assertThat(
                        BigDecimal(data.getValue("fee").toString())
                    ).isEqualByComparingTo(BigDecimal("0.015")) // 1 * 0.015 = 0.015 ETH

                    assertThat(
                        BigDecimal(data.getValue("receiveAmount").toString())
                    ).isEqualByComparingTo(BigDecimal("39400")) // (1 - 0.015) * 40000 = 39400 ZAR
                }
                testContext.completeNow()
            })
    }

}
