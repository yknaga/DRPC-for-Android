/*
 *
 *  ******************************************************************
 *  *  * Copyright (C) 2022
 *  *  * ImgurApiService.kt is part of Rpc
 *  *  *  and can not be copied and/or distributed without the express
 *  *  * permission of yzziK(Vaibhav)
 *  *  *****************************************************************
 *
 *
 */

package com.my.rpc.data.remote

import com.my.rpc.data.rpc.Constants.APPLICATION_ID
import io.ktor.client.HttpClient
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.client.request.headers
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.client.statement.bodyAsText
import io.ktor.http.Headers
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.URI
import javax.inject.Inject

class ImgurApiService @Inject constructor(
    private val client: HttpClient,
    @Discord private val discordBaseUrl: String,
    @Imgur private val imgurBaseUrl: String,
) {
    suspend fun getImage(
        url: String,
        token: String,
        applicationId: String = APPLICATION_ID
    ) = runCatching {
        client.post {
            url("$discordBaseUrl/applications/$applicationId/external-assets")
            headers {
                append(HttpHeaders.Authorization, token)
                append(HttpHeaders.ContentType, "application/json")
            }
            setBody(mapOf("urls" to arrayOf(url)))
        }
    }

    suspend fun uploadImage(file: File, clientId: String) = runCatching {
        client.post {
            url("$imgurBaseUrl/image")
            headers {
                append(HttpHeaders.Authorization, "Client-ID $clientId")
            }
            contentType(ContentType.MultiPart.FormData)
            setBody(
                MultiPartFormDataContent(
                    formData {
                        append("image", file.readBytes())
                        append("type", "raw")
                    }
                )
            )
        }
    }

    /**
     * Uploads an image as an attachment of the authorized application
     * and returns its presence asset key ("mp:attachments/...?...").
     * This is how social-layer clients show local artwork: the signed
     * link belongs to the application, unlike the third-party upload
     * proxy used by the account-token login. Requires Activities to
     * be enabled for the application. The link expires after a day.
     */
    suspend fun uploadAttachment(
        file: File,
        token: String,
        applicationId: String
    ): String? = runCatching {
        val response = client.post {
            url("$discordBaseUrl/applications/$applicationId/attachment")
            headers {
                append(HttpHeaders.Authorization, token)
            }
            setBody(
                MultiPartFormDataContent(
                    formData {
                        append(
                            "file",
                            file.readBytes(),
                            Headers.build {
                                append(HttpHeaders.ContentType, "image/png")
                                append(
                                    HttpHeaders.ContentDisposition,
                                    "filename=\"artwork.png\""
                                )
                            }
                        )
                    }
                )
            )
        }
        if (response.status != HttpStatusCode.OK) return@runCatching null
        val proxyUrl = Json.parseToJsonElement(response.bodyAsText())
            .jsonObject["attachment"]?.jsonObject
            ?.get("proxy_url")?.jsonPrimitive?.content
            ?: return@runCatching null
        val uri = URI(proxyUrl)
        val query = uri.rawQuery ?: return@runCatching null
        "mp:" + uri.rawPath.removePrefix("/") + "?" + query
    }.getOrNull()

}
