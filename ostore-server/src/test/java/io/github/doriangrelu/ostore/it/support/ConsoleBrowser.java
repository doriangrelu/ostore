/*
 * Copyright 2026 the OStore contributors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.github.doriangrelu.ostore.it.support;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * Navigateur minimal de la console (ADR-0008 §4) : garde les cookies, suit les redirections et remplit le formulaire
 * de connexion de Keycloak, comme le ferait un administrateur. Les appels à l'API partent avec la session, et avec le
 * jeton CSRF quand on le demande.
 *
 * <p>Cookies et redirections sont gérés ici plutôt que par {@code java.net.CookieManager}, qui ne renvoie pas les
 * cookies d'un hôte sans point ({@code localhost}, celui de Keycloak). Les cookies sont rangés par hôte et port,
 * sans tenir compte de leur chemin : assez pour deux serveurs de test.
 */
public final class ConsoleBrowser {

    /** Cookie et en-tête du jeton CSRF de la console. */
    public static final String CSRF_COOKIE = "XSRF-TOKEN";

    private static final String CSRF_HEADER = "X-XSRF-TOKEN";

    private static final int MAX_REDIRECTS = 10;

    private static final Pattern LOGIN_FORM = Pattern.compile("id=\"kc-form-login\"[^>]*action=\"([^\"]+)\"");

    private static final Pattern EXPIRED = Pattern.compile("(?i)max-age=0|expires=thu, 01[ -]jan[ -]1970");

    private final String baseUrl;

    private final Map<String, Map<String, String>> cookies = new HashMap<>();

    private final List<String> setCookies = new ArrayList<>();

    private final HttpClient client =
            HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();

    public ConsoleBrowser(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    /**
     * Ouvre la connexion de la console, remplit le formulaire de Keycloak et suit le retour vers OStore.
     *
     * @return la dernière réponse, celle de la page où mène la connexion
     */
    public HttpResponse<String> login(String username, String password) {
        var loginPage = get("/oauth2/authorization/ostore-console");
        var form = LOGIN_FORM.matcher(loginPage.body());
        if (!form.find()) {
            throw new IllegalStateException("No Keycloak login form in: " + loginPage.body());
        }

        var action = URI.create(form.group(1).replace("&amp;", "&"));
        var body = "username=" + encode(username) + "&password=" + encode(password) + "&credentialId=";
        return navigate(HttpRequest.newBuilder(action)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body)));
    }

    /** {@code GET} d'un chemin d'OStore, avec la session. */
    public HttpResponse<String> get(String path) {
        return navigate(HttpRequest.newBuilder(URI.create(baseUrl + path)).GET());
    }

    /** Appel d'OStore avec la session, corps JSON facultatif, jeton CSRF joint si {@code withCsrf}. */
    public HttpResponse<String> send(String method, String path, @Nullable String json, boolean withCsrf) {
        var request = HttpRequest.newBuilder(URI.create(baseUrl + path))
                .method(
                        method,
                        json == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(json));
        if (json != null) {
            request.header("Content-Type", "application/json");
        }
        if (withCsrf) {
            request.header(CSRF_HEADER, cookie(CSRF_COOKIE).orElseThrow());
        }
        return navigate(request);
    }

    /** Appel d'OStore avec la session et, en plus, un jeton {@code Bearer} (sans jeton CSRF). */
    public HttpResponse<String> sendWithToken(String method, String path, @Nullable String json, String token) {
        var request = HttpRequest.newBuilder(URI.create(baseUrl + path))
                .header("Authorization", "Bearer " + token)
                .method(
                        method,
                        json == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(json));
        if (json != null) {
            request.header("Content-Type", "application/json");
        }
        return navigate(request);
    }

    /** En-têtes {@code Set-Cookie} reçus d'OStore, tels quels (attributs compris). */
    public List<String> setCookieHeaders() {
        return List.copyOf(setCookies);
    }

    /** Valeur d'un cookie reçu d'OStore. */
    public Optional<String> cookie(String name) {
        return Optional.ofNullable(jar(URI.create(baseUrl)).get(name));
    }

    /** Envoie la requête et suit les redirections, en {@code GET} comme un navigateur. */
    private HttpResponse<String> navigate(HttpRequest.Builder request) {
        var response = exchange(request);
        for (var hops = 0; isRedirect(response) && hops < MAX_REDIRECTS; hops++) {
            var location = response.uri()
                    .resolve(response.headers().firstValue("Location").orElseThrow());
            response = exchange(HttpRequest.newBuilder(location).GET());
        }
        return response;
    }

    private HttpResponse<String> exchange(HttpRequest.Builder builder) {
        var uri = builder.build().uri();
        var jar = jar(uri);
        if (!jar.isEmpty()) {
            builder.header(
                    "Cookie",
                    jar.entrySet().stream()
                            .map(cookie -> cookie.getKey() + "=" + cookie.getValue())
                            .collect(Collectors.joining("; ")));
        }

        var response = send(builder.build());
        var setCookie = response.headers().allValues("Set-Cookie");
        setCookie.forEach(header -> keep(jar, header));
        if (uri.getAuthority().equals(URI.create(baseUrl).getAuthority())) {
            setCookies.addAll(setCookie);
        }
        return response;
    }

    private static void keep(Map<String, String> jar, String setCookie) {
        var pair = setCookie.split(";", 2)[0];
        var separator = pair.indexOf('=');
        var name = pair.substring(0, separator).trim();
        if (EXPIRED.matcher(setCookie).find()) {
            jar.remove(name);
        } else {
            jar.put(name, pair.substring(separator + 1).trim());
        }
    }

    private Map<String, String> jar(URI uri) {
        return cookies.computeIfAbsent(uri.getHost() + ":" + uri.getPort(), ignored -> new LinkedHashMap<>());
    }

    private static boolean isRedirect(HttpResponse<String> response) {
        return response.statusCode() >= 300
                && response.statusCode() < 400
                && response.headers().firstValue("Location").isPresent();
    }

    private HttpResponse<String> send(HttpRequest request) {
        try {
            return client.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(exception);
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
