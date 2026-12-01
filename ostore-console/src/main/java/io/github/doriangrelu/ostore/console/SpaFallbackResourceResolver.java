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
package io.github.doriangrelu.ostore.console;

import java.io.IOException;
import org.jspecify.annotations.Nullable;
import org.springframework.core.io.Resource;
import org.springframework.web.servlet.resource.PathResourceResolver;

/**
 * Résolution des fichiers de la console : un fichier présent est servi tel quel ; un fichier absent sous
 * {@code _app/} (scripts et styles du build) reste un {@code 404} ; tout autre chemin est une route de la SPA (ex.
 * {@code /console/buckets/factures.2026}, les noms pouvant contenir des points) et reçoit {@code index.html}, que le
 * routeur de la SPA interprète.
 */
final class SpaFallbackResourceResolver extends PathResourceResolver {

    private static final String INDEX = "index.html";
    private static final String BUILD_FILES = "_app/";

    @Override
    protected @Nullable Resource getResource(String resourcePath, Resource location) throws IOException {
        var resource = super.getResource(resourcePath, location);
        if (resource != null || resourcePath.startsWith(BUILD_FILES)) {
            return resource;
        }
        return super.getResource(INDEX, location);
    }
}
