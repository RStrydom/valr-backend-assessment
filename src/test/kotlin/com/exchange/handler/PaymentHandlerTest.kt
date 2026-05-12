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
class PaymentHandlerTest {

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
    fun `missing quoteId should return 400`(vertx: Vertx, testContext: VertxTestContext) {
        client.post(port, "localhost", "/payments")
            .sendJsonObject(
                JsonObject()
                    .put("customerReference", "customer-123")
            )
            .onComplete(testContext.succeeding { response ->
                testContext.verify {
                    assertThat(response.statusCode()).isEqualTo(400)
                }
                testContext.completeNow()
            })
    }

    @Test
    fun `missing customerReference should return 400`(vertx: Vertx, testContext: VertxTestContext) {
        client.post(port, "localhost", "/payments")
            .sendJsonObject(
                JsonObject()
                    .put("quoteId", "some-quote-id")
            )
            .onComplete(testContext.succeeding { response ->
                testContext.verify {
                    assertThat(response.statusCode()).isEqualTo(400)
                }
                testContext.completeNow()
            })
    }

    @Test
    fun `unknown quote should return 404`(vertx: Vertx, testContext: VertxTestContext) {
        client.post(port, "localhost", "/payments")
            .sendJsonObject(
                JsonObject()
                    .put("quoteId", "non-existent-quote")
                    .put("customerReference", "customer-123")
            )
            .onComplete(testContext.succeeding { response ->
                testContext.verify {
                    assertThat(response.statusCode()).isEqualTo(404)
                }
                testContext.completeNow()
            })
    }

    @Test
    fun `creating a payment against a valid quote`(vertx: Vertx, testContext: VertxTestContext) {
        whenever(valrClient.getMarketPrice("ETHZAR")).thenReturn(BigDecimal("40000"))

        client.post(port, "localhost", "/quotes")
            .sendJsonObject(
                JsonObject()
                    .put("currencyPair", "ETHZAR")
                    .put("payAmount", "40000.00")
                    .put("side", "BUY")
            )
            .onComplete(testContext.succeeding { quoteResponse ->
                val quoteId = quoteResponse.bodyAsJsonObject().getJsonObject("data").getString("id")
                client.post(port, "localhost", "/payments")
                    .sendJsonObject(
                        JsonObject()
                            .put("quoteId", quoteId)
                            .put("customerReference", "customer-123")
                    )
                    .onComplete(testContext.succeeding { response ->
                        testContext.verify {
                            assertThat(response.statusCode()).isEqualTo(201)
                            val data = response.bodyAsJsonObject().getJsonObject("data")
                            assertThat(data.getString("status")).isEqualTo("PENDING")
                            assertThat(data.getString("quoteId")).isEqualTo(quoteId)
                        }
                        testContext.completeNow()
                    })
            })
    }

    @Test
    fun `executing a pending payment should return 202 and PROCESSING status`(
        vertx: Vertx,
        testContext: VertxTestContext
    ) {
        whenever(valrClient.getMarketPrice("ETHZAR")).thenReturn(BigDecimal("40000"))

        client.post(port, "localhost", "/quotes")
            .sendJsonObject(
                JsonObject()
                    .put("currencyPair", "ETHZAR")
                    .put("payAmount", "40000.00")
                    .put("side", "BUY")
            )
            .onComplete(testContext.succeeding { quoteResponse ->
                val quoteId = quoteResponse.bodyAsJsonObject().getJsonObject("data").getString("id")
                client.post(port, "localhost", "/payments")
                    .sendJsonObject(
                        JsonObject()
                            .put("quoteId", quoteId)
                            .put("customerReference", "customer-123")
                    )
                    .onComplete(testContext.succeeding { paymentResponse ->
                        val paymentId = paymentResponse.bodyAsJsonObject().getJsonObject("data").getString("id")
                        client.post(port, "localhost", "/payments/$paymentId/execute")
                            .send()
                            .onComplete(testContext.succeeding { response ->
                                testContext.verify {
                                    assertThat(response.statusCode()).isEqualTo(202)
                                    assertThat(
                                        response.bodyAsJsonObject().getJsonObject("data").getString("status")
                                    ).isEqualTo("PROCESSING")
                                }
                                testContext.completeNow()
                            })
                    })
            })
    }

    @Test
    fun `refunding unknown payment should return 404`(vertx: Vertx, testContext: VertxTestContext) {
        client.post(port, "localhost", "/payments/non-existent/refund")
            .send()
            .onComplete(testContext.succeeding { response ->
                testContext.verify {
                    assertThat(response.statusCode()).isEqualTo(404)
                }
                testContext.completeNow()
            })
    }

    @Test
    fun `refunding a non-completed payment should return 409`(vertx: Vertx, testContext: VertxTestContext) {
        whenever(valrClient.getMarketPrice("ETHZAR")).thenReturn(BigDecimal("40000"))

        client.post(port, "localhost", "/quotes")
            .sendJsonObject(
                JsonObject()
                    .put("currencyPair", "ETHZAR")
                    .put("payAmount", "40000.00")
                    .put("side", "BUY")
            )
            .onComplete(testContext.succeeding { quoteResponse ->
                val quoteId = quoteResponse.bodyAsJsonObject().getJsonObject("data").getString("id")
                client.post(port, "localhost", "/payments")
                    .sendJsonObject(
                        JsonObject()
                            .put("quoteId", quoteId)
                            .put("customerReference", "customer-123")
                    )
                    .onComplete(testContext.succeeding { paymentResponse ->
                        val paymentId = paymentResponse.bodyAsJsonObject().getJsonObject("data").getString("id")
                        client.post(port, "localhost", "/payments/$paymentId/refund")
                            .send()
                            .onComplete(testContext.succeeding { response ->
                                testContext.verify {
                                    assertThat(response.statusCode()).isEqualTo(409)
                                }
                                testContext.completeNow()
                            })
                    })
            })
    }

    @Test
    fun `refunding a completed payment should return REFUNDED`(vertx: Vertx, testContext: VertxTestContext) {
        whenever(valrClient.getMarketPrice("ETHZAR")).thenReturn(BigDecimal("40000"))

        client.post(port, "localhost", "/quotes")
            .sendJsonObject(
                JsonObject()
                    .put("currencyPair", "ETHZAR")
                    .put("payAmount", "40000.00")
                    .put("side", "BUY")
            )
            .onComplete(testContext.succeeding { quoteResponse ->
                val quoteId = quoteResponse.bodyAsJsonObject().getJsonObject("data").getString("id")
                client.post(port, "localhost", "/payments")
                    .sendJsonObject(
                        JsonObject()
                            .put("quoteId", quoteId)
                            .put("customerReference", "customer-123")
                    )
                    .onComplete(testContext.succeeding { paymentResponse ->
                        val paymentId = paymentResponse.bodyAsJsonObject().getJsonObject("data").getString("id")
                        client.post(port, "localhost", "/payments/$paymentId/execute")
                            .send()
                            .onComplete(testContext.succeeding {
                                vertx.setTimer(1000L) {
                                    client.post(port, "localhost", "/payments/$paymentId/refund")
                                        .send()
                                        .onComplete(testContext.succeeding { response ->
                                            testContext.verify {
                                                assertThat(response.statusCode()).isEqualTo(200)
                                                assertThat(
                                                    response.bodyAsJsonObject().getJsonObject("data")
                                                        .getString("status")
                                                ).isEqualTo("REFUNDED")
                                            }
                                            testContext.completeNow()
                                        })
                                }
                            })
                    })
            })
    }

    @Test
    fun `status of unknown payment should return 404`(vertx: Vertx, testContext: VertxTestContext) {
        client.get(port, "localhost", "/payments/non-existent/status")
            .send()
            .onComplete(testContext.succeeding { response ->
                testContext.verify {
                    assertThat(response.statusCode()).isEqualTo(404)
                }
                testContext.completeNow()
            })
    }

    @Test
    fun `status endpoint should return current status, history and quote after creation`(
        vertx: Vertx,
        testContext: VertxTestContext
    ) {
        whenever(valrClient.getMarketPrice("ETHZAR")).thenReturn(BigDecimal("40000"))

        client.post(port, "localhost", "/quotes")
            .sendJsonObject(
                JsonObject()
                    .put("currencyPair", "ETHZAR")
                    .put("payAmount", "40000.00")
                    .put("side", "BUY")
            )
            .onComplete(testContext.succeeding { quoteResponse ->
                val quoteId = quoteResponse.bodyAsJsonObject().getJsonObject("data").getString("id")
                client.post(port, "localhost", "/payments")
                    .sendJsonObject(
                        JsonObject()
                            .put("quoteId", quoteId)
                            .put("customerReference", "customer-123")
                    )
                    .onComplete(testContext.succeeding { paymentResponse ->
                        val paymentId = paymentResponse.bodyAsJsonObject().getJsonObject("data").getString("id")
                        client.get(port, "localhost", "/payments/$paymentId/status")
                            .send()
                            .onComplete(testContext.succeeding { response ->
                                testContext.verify {
                                    assertThat(response.statusCode()).isEqualTo(200)
                                    val data = response.bodyAsJsonObject().getJsonObject("data")
                                    assertThat(data.getString("status")).isEqualTo("PENDING")
                                    assertThat(data.getJsonArray("statusChangeHistory").size()).isEqualTo(1)
                                    assertThat(data.getJsonObject("quote").getString("id")).isEqualTo(quoteId)
                                }
                                testContext.completeNow()
                            })
                    })
            })
    }

    @Test
    fun `status endpoint should return current status, history and quote after execute`(
        vertx: Vertx,
        testContext: VertxTestContext
    ) {
        whenever(valrClient.getMarketPrice("ETHZAR")).thenReturn(BigDecimal("40000"))

        client.post(port, "localhost", "/quotes")
            .sendJsonObject(
                JsonObject()
                    .put("currencyPair", "ETHZAR")
                    .put("payAmount", "40000.00")
                    .put("side", "BUY")
            )
            .onComplete(testContext.succeeding { quoteResponse ->
                val quoteId = quoteResponse.bodyAsJsonObject().getJsonObject("data").getString("id")
                client.post(port, "localhost", "/payments")
                    .sendJsonObject(
                        JsonObject()
                            .put("quoteId", quoteId)
                            .put("customerReference", "customer-123")
                    )
                    .onComplete(testContext.succeeding { paymentResponse ->
                        val paymentId = paymentResponse.bodyAsJsonObject().getJsonObject("data").getString("id")
                        client.post(port, "localhost", "/payments/$paymentId/execute")
                            .send()
                            .onComplete(testContext.succeeding {
                                client.get(port, "localhost", "/payments/$paymentId/status")
                                    .send()
                                    .onComplete(testContext.succeeding { response ->
                                        testContext.verify {
                                            assertThat(response.statusCode()).isEqualTo(200)
                                            val data = response.bodyAsJsonObject().getJsonObject("data")
                                            assertThat(data.getString("status")).isEqualTo("PROCESSING")
                                            assertThat(data.getJsonArray("statusChangeHistory").size()).isEqualTo(2)
                                            assertThat(data.getJsonObject("quote").getString("id")).isEqualTo(quoteId)
                                        }
                                        testContext.completeNow()
                                    })
                            })
                    })
            })
    }

    @Test
    fun `status endpoint should return current status, history and quote`(vertx: Vertx, testContext: VertxTestContext) {
        whenever(valrClient.getMarketPrice("ETHZAR")).thenReturn(BigDecimal("40000"))

        client.post(port, "localhost", "/quotes")
            .sendJsonObject(
                JsonObject()
                    .put("currencyPair", "ETHZAR")
                    .put("payAmount", "40000.00")
                    .put("side", "BUY")
            )
            .onComplete(testContext.succeeding { quoteResponse ->
                val quoteId = quoteResponse.bodyAsJsonObject().getJsonObject("data").getString("id")
                client.post(port, "localhost", "/payments")
                    .sendJsonObject(
                        JsonObject()
                            .put("quoteId", quoteId)
                            .put("customerReference", "customer-123")
                    )
                    .onComplete(testContext.succeeding { paymentResponse ->
                        val paymentId = paymentResponse.bodyAsJsonObject().getJsonObject("data").getString("id")
                        client.post(port, "localhost", "/payments/$paymentId/execute")
                            .send()
                            .onComplete(testContext.succeeding {
                                vertx.setTimer(1000L) {
                                    client.get(port, "localhost", "/payments/$paymentId/status")
                                        .send()
                                        .onComplete(testContext.succeeding { response ->
                                            testContext.verify {
                                                assertThat(response.statusCode()).isEqualTo(200)
                                                val data = response.bodyAsJsonObject().getJsonObject("data")
                                                assertThat(data.getString("status")).isEqualTo("COMPLETED")
                                                assertThat(data.getJsonArray("statusChangeHistory").size()).isEqualTo(3)
                                                assertThat(data.getJsonObject("quote").getString("id")).isEqualTo(
                                                    quoteId
                                                )
                                            }
                                            testContext.completeNow()
                                        })
                                }
                            })
                    })
            })
    }

    @Test
    fun `status history should be in order`(vertx: Vertx, testContext: VertxTestContext) {
        whenever(valrClient.getMarketPrice("ETHZAR")).thenReturn(BigDecimal("40000"))

        client.post(port, "localhost", "/quotes")
            .sendJsonObject(
                JsonObject()
                    .put("currencyPair", "ETHZAR")
                    .put("payAmount", "40000.00")
                    .put("side", "BUY")
            )
            .onComplete(testContext.succeeding { quoteResponse ->
                val quoteId = quoteResponse.bodyAsJsonObject().getJsonObject("data").getString("id")
                client.post(port, "localhost", "/payments")
                    .sendJsonObject(
                        JsonObject()
                            .put("quoteId", quoteId)
                            .put("customerReference", "customer-123")
                    )
                    .onComplete(testContext.succeeding { paymentResponse ->
                        val paymentId = paymentResponse.bodyAsJsonObject().getJsonObject("data").getString("id")
                        client.post(port, "localhost", "/payments/$paymentId/execute")
                            .send()
                            .onComplete(testContext.succeeding {
                                vertx.setTimer(1000L) {
                                    client.get(port, "localhost", "/payments/$paymentId/status")
                                        .send()
                                        .onComplete(testContext.succeeding { response ->
                                            testContext.verify {
                                                val history = response.bodyAsJsonObject()
                                                    .getJsonObject("data")
                                                    .getJsonArray("statusChangeHistory")
                                                assertThat(
                                                    history.getJsonObject(0).getString("status")
                                                ).isEqualTo("PENDING")
                                                assertThat(
                                                    history.getJsonObject(1).getString("status")
                                                ).isEqualTo("PROCESSING")
                                                assertThat(
                                                    history.getJsonObject(2).getString("status")
                                                ).isEqualTo("COMPLETED")
                                            }
                                            testContext.completeNow()
                                        })
                                }
                            })
                    })
            })
    }

}
