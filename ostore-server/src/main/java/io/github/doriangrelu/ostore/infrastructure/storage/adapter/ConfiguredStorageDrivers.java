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
package io.github.doriangrelu.ostore.infrastructure.storage.adapter;

import static java.util.function.Function.identity;
import static java.util.stream.Collectors.toMap;

import io.github.doriangrelu.ostore.application.port.out.DriverInstance;
import io.github.doriangrelu.ostore.application.port.out.PathLayout;
import io.github.doriangrelu.ostore.application.port.out.StorageDrivers;
import io.github.doriangrelu.ostore.domain.exception.StorageDriverNotFoundException;
import io.github.doriangrelu.ostore.driver.spi.StorageDriver;
import io.github.doriangrelu.ostore.driver.spi.StorageDriverFactory;
import io.github.doriangrelu.ostore.driver.spi.layout.BlobPathLayout;
import io.github.doriangrelu.ostore.infrastructure.properties.StorageProperties;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.ServiceLoader;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Instances de drivers créées au démarrage à partir de {@code ostore.storage}.
 *
 * <p>Types de drivers et stratégies de chemins sont découverts par {@link ServiceLoader} : un driver ou une
 * stratégie tiers s'ajoute simplement au classpath. Toute incohérence de configuration (type ou stratégie
 * inconnus, driver par défaut absent) fait échouer le démarrage.
 */
public final class ConfiguredStorageDrivers implements StorageDrivers, AutoCloseable {

    /**
     * Garde-fou si un driver tiers déclare montrable une propriété au nom de secret : elle est retirée (ADR-0019
     * §1).
     */
    private static final Pattern SECRET_NAME =
            Pattern.compile("(?i).*(secret|password|passwd|token|credential|access-key|private-key).*");

    private static final Logger LOG = LoggerFactory.getLogger(ConfiguredStorageDrivers.class);

    private final Map<String, Instance> instances;
    private final Map<String, BlobPathLayout> layouts;

    public ConfiguredStorageDrivers(StorageProperties properties) {
        var classLoader = getClass().getClassLoader();
        var factories = ServiceLoader.load(StorageDriverFactory.class, classLoader).stream()
                .map(ServiceLoader.Provider::get)
                .collect(toMap(StorageDriverFactory::type, identity()));
        this.layouts = ServiceLoader.load(BlobPathLayout.class, classLoader).stream()
                .map(ServiceLoader.Provider::get)
                .collect(toMap(BlobPathLayout::name, identity()));
        this.instances = properties.drivers().entrySet().stream()
                .collect(toMap(
                        Map.Entry::getKey, entry -> create(entry.getKey(), entry.getValue(), factories, layouts)));
        if (!instances.containsKey(properties.defaultDriver())) {
            throw new IllegalStateException(
                    "ostore.storage.default-driver '%s' is not configured".formatted(properties.defaultDriver()));
        }
    }

    @Override
    public StorageDriver driver(String driverId) {
        return instance(driverId).driver();
    }

    @Override
    public BlobPathLayout layout(String driverId) {
        return instance(driverId).layout();
    }

    @Override
    public List<DriverInstance> instances() {
        return instances.entrySet().stream()
                .map(entry -> entry.getValue().describe(entry.getKey()))
                .sorted(Comparator.comparing(DriverInstance::id))
                .toList();
    }

    @Override
    public BlobPathLayout layoutFor(String driverId, @Nullable String layout) {
        if (layout == null) {
            return layout(driverId);
        }
        var named = layouts.get(layout);
        if (named == null) {
            LOG.warn(
                    "Path layout '{}' is no longer available, new blobs follow the layout of driver '{}'",
                    layout,
                    driverId);
            return layout(driverId);
        }
        return named;
    }

    @Override
    public Optional<BlobPathLayout> layoutNamed(String name) {
        return Optional.ofNullable(layouts.get(name));
    }

    @Override
    public List<PathLayout> layouts() {
        return layouts.values().stream()
                .map(layout -> new PathLayout(layout.name(), layout.description()))
                .sorted(Comparator.comparing(PathLayout::name))
                .toList();
    }

    @Override
    public Optional<String> typeOf(String driverId) {
        return Optional.ofNullable(instances.get(driverId)).map(Instance::type);
    }

    @Override
    public void close() throws Exception {
        for (var instance : instances.values()) {
            if (instance.driver() instanceof AutoCloseable closeable) {
                closeable.close();
            }
        }
    }

    private Instance instance(String driverId) {
        return Optional.ofNullable(instances.get(driverId))
                .orElseThrow(() -> new StorageDriverNotFoundException(driverId));
    }

    private static Instance create(
            String id,
            StorageProperties.Driver config,
            Map<String, StorageDriverFactory> factories,
            Map<String, BlobPathLayout> layouts) {
        var factory = Optional.ofNullable(factories.get(config.type()))
                .orElseThrow(() -> new IllegalStateException("Storage driver '%s': unknown type '%s' (available: %s)"
                        .formatted(id, config.type(), factories.keySet())));
        var driver = factory.create(id, config.properties());
        var layoutName = Optional.ofNullable(config.layout()).orElseGet(driver::defaultLayout);
        var layout = Optional.ofNullable(layouts.get(layoutName))
                .orElseThrow(() -> new IllegalStateException("Storage driver '%s': unknown layout '%s' (available: %s)"
                        .formatted(id, layoutName, layouts.keySet())));
        return new Instance(
                config.type(),
                Objects.requireNonNullElse(factory.description(), ""),
                publicProperties(factory, config),
                driver,
                layout);
    }

    /** Propriétés montrables déclarées par le driver, sans valeur vide ni nom de secret. */
    private static Map<String, String> publicProperties(StorageDriverFactory factory, StorageProperties.Driver config) {
        var declared =
                Objects.requireNonNullElse(factory.publicProperties(config.properties()), Map.<String, String>of());
        var shown = new LinkedHashMap<String, String>();
        declared.forEach((name, value) -> {
            if (value != null && !SECRET_NAME.matcher(name).matches()) {
                shown.put(name, value);
            }
        });
        return Collections.unmodifiableMap(shown);
    }

    /** Driver configuré, son type, sa description, ses propriétés montrables et sa stratégie de chemins. */
    private record Instance(
            String type,
            String description,
            Map<String, String> publicProperties,
            StorageDriver driver,
            BlobPathLayout layout) {

        DriverInstance describe(String id) {
            return new DriverInstance(id, type, description, layout.name(), publicProperties);
        }
    }
}
