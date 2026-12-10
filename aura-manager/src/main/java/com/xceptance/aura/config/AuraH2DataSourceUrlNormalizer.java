/*
 * Neodymium AI — Dual-Licensed: GNU AGPLv3 + Commercial
 *
 * Copyright (c) 2026 Xceptance Software Technologies GmbH
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Alternatively, this program may be used under the terms of a commercial
 * license agreement provided by Xceptance Software Technologies GmbH.
 * For commercial licensing terms, please visit https://www.xceptance.com/
 * or contact support@xceptance.com.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package com.xceptance.aura.config;

import com.zaxxer.hikari.HikariDataSource;
import java.nio.file.Path;
import java.nio.file.Paths;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Normalizes file-backed H2 JDBC URLs on {@link HikariDataSource} beans before pool initialization so
 * relative {@code aura.home} paths (such as {@code --aura.home=custom-aura-home}) and empty
 * {@code --aura.home=} overrides resolve safely to absolute directories instead of failing H2 2.x's
 * {@code URL_RELATIVE_TO_CWD} check or targeting {@code /data/auradb}.
 *
 * @author AI-generated: Gemini 4 Carbon
 * @author Xceptance GmbH 2026
 */
@Component
public class AuraH2DataSourceUrlNormalizer implements BeanPostProcessor
{
    private static final String H2_FILE_PREFIX = "jdbc:h2:file:";

    private final Environment environment;
    private final ObjectProvider<AuraManagerProperties> propertiesProvider;
    private final AuraManagerProperties directProperties;

    @Autowired
    public AuraH2DataSourceUrlNormalizer(
        final Environment environment,
        final ObjectProvider<AuraManagerProperties> propertiesProvider)
    {
        this.environment = environment;
        this.propertiesProvider = propertiesProvider;
        this.directProperties = null;
    }

    public AuraH2DataSourceUrlNormalizer(final Environment environment, final AuraManagerProperties properties)
    {
        this.environment = environment;
        this.propertiesProvider = null;
        this.directProperties = properties != null ? properties : new AuraManagerProperties();
    }

    @Override
    public Object postProcessBeforeInitialization(final Object bean, final String beanName) throws BeansException
    {
        if (bean instanceof HikariDataSource hikari)
        {
            final String rawAuraHome = environment != null ? environment.getProperty("aura.home") : null;
            final String currentUrl = hikari.getJdbcUrl();
            final String normalizedUrl = normalizeH2JdbcUrl(currentUrl, rawAuraHome, resolveProperties().resolveHomeDir());
            if (normalizedUrl != null && !normalizedUrl.equals(currentUrl))
            {
                hikari.setJdbcUrl(normalizedUrl);
            }
        }
        return bean;
    }

    private AuraManagerProperties resolveProperties()
    {
        if (directProperties != null)
        {
            return directProperties;
        }
        return propertiesProvider != null
            ? propertiesProvider.getIfAvailable(AuraManagerProperties::new)
            : new AuraManagerProperties();
    }

    /**
     * Normalizes a {@code jdbc:h2:file:...} URL into an absolute path URL, rescuing empty {@code aura.home}
     * expansions ({@code /data/auradb}) and relative paths without a {@code ./} prefix.
     *
     * @param jdbcUrl original JDBC URL
     * @param rawAuraHome raw {@code aura.home} property value, may be {@code null} or blank
     * @param resolvedHomeDir normalized home directory resolved from {@link AuraManagerProperties}
     * @return normalized JDBC URL (or {@code jdbcUrl} unchanged when not a relative file H2 URL)
     */
    public static String normalizeH2JdbcUrl(final String jdbcUrl, final String rawAuraHome, final Path resolvedHomeDir)
    {
        if (jdbcUrl == null || !jdbcUrl.startsWith(H2_FILE_PREFIX))
        {
            return jdbcUrl;
        }
        final String rest = jdbcUrl.substring(H2_FILE_PREFIX.length());
        final int semiIdx = rest.indexOf(';');
        final String rawPathPart = (semiIdx >= 0 ? rest.substring(0, semiIdx) : rest).trim();
        final String optionsSuffix = semiIdx >= 0 ? rest.substring(semiIdx) : "";
        if (rawPathPart.isEmpty() || rawPathPart.startsWith("~"))
        {
            return jdbcUrl;
        }
        final Path effectiveBaseHome = resolvedHomeDir != null
            ? resolvedHomeDir.toAbsolutePath().normalize()
            : Paths.get(".").toAbsolutePath().normalize();
        if ((rawAuraHome == null || rawAuraHome.isBlank())
            && ("/data/auradb".equals(rawPathPart) || "\\data\\auradb".equals(rawPathPart)))
        {
            final Path fixed = effectiveBaseHome.resolve("data/auradb").normalize();
            return H2_FILE_PREFIX + fixed.toString().replace('\\', '/') + optionsSuffix;
        }
        final Path absPath = Paths.get(rawPathPart).toAbsolutePath().normalize();
        return H2_FILE_PREFIX + absPath.toString().replace('\\', '/') + optionsSuffix;
    }
}
