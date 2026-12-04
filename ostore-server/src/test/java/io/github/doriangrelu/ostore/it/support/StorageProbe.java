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

import io.github.doriangrelu.ostore.application.port.out.ObjectRepository;
import io.github.doriangrelu.ostore.application.port.out.StorageDrivers;
import io.github.doriangrelu.ostore.application.port.out.UploadRepository;
import io.github.doriangrelu.ostore.domain.model.StoredObject;
import io.github.doriangrelu.ostore.domain.model.UploadPart;
import io.github.doriangrelu.ostore.domain.model.vo.BlobLocation;
import io.github.doriangrelu.ostore.driver.spi.model.BlobPath;
import java.util.List;
import java.util.UUID;

/**
 * Regard sur le stockage physique, pour vérifier ce que l'API ne montre pas : chemin enregistré en base et
 * présence réelle du blob sur son driver (purge).
 */
public final class StorageProbe {

    private final ObjectRepository objects;
    private final UploadRepository uploads;
    private final StorageDrivers drivers;

    StorageProbe(ObjectRepository objects, UploadRepository uploads, StorageDrivers drivers) {
        this.objects = objects;
        this.uploads = uploads;
        this.drivers = drivers;
    }

    /** Emplacement enregistré en base pour le contenu courant de l'objet. */
    public BlobLocation blobOf(UUID objectId) {
        return objects.find(objectId).map(StoredObject::blob).orElseThrow();
    }

    /** Emplacements enregistrés des parties reçues d'un envoi ouvert, par numéro croissant. */
    public List<BlobLocation> partBlobsOf(UUID uploadId) {
        return uploads.parts(uploadId).stream().map(UploadPart::blob).toList();
    }

    /** Indique si le blob existe encore sur son driver. */
    public boolean exists(BlobLocation location) {
        return drivers.driver(location.driverId()).exists(new BlobPath(location.path()));
    }
}
