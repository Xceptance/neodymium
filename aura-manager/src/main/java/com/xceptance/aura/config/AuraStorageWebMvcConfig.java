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

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.file.Path;
import java.util.Locale;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.ResourceHttpRequestHandler;

/**
 * Registers dynamic static resource mappings for locally stored attachments based on {@link AuraManagerProperties}.
 * Replaces hardcoded {@code file:./storage/attachments/} static resource entries so attachment directories can live anywhere.
 *
 * @author AI-generated: Gemini 4 Neon
 * @author Xceptance GmbH 2026
 */
@Configuration
public class AuraStorageWebMvcConfig implements WebMvcConfigurer
{
    private final AuraManagerProperties properties;

    public AuraStorageWebMvcConfig(final AuraManagerProperties properties)
    {
        this.properties = properties != null ? properties : new AuraManagerProperties();
    }

    @Override
    public void addResourceHandlers(final ResourceHandlerRegistry registry)
    {
        final Path runsAttachmentsDir = properties.resolveAttachmentsDir().resolve("runs").toAbsolutePath().normalize();
        String resourceLocation = runsAttachmentsDir.toUri().toString();
        if (!resourceLocation.endsWith("/"))
        {
            resourceLocation = resourceLocation + "/";
        }
        registry.addResourceHandler("/runs/**")
            .addResourceLocations(resourceLocation);
    }

    @Override
    public void addInterceptors(final InterceptorRegistry registry)
    {
        registry.addInterceptor(new HandlerInterceptor()
        {
            @Override
            public boolean preHandle(
                final HttpServletRequest request,
                final HttpServletResponse response,
                final Object handler)
            {
                if (!(handler instanceof ResourceHttpRequestHandler))
                {
                    return true;
                }
                response.setHeader("X-Content-Type-Options", "nosniff");
                final String uri = request.getRequestURI();
                final boolean isPlainPdf = uri != null
                    && !uri.contains(";")
                    && uri.toLowerCase(Locale.ROOT).endsWith(".pdf");
                if (!isPlainPdf)
                {
                    response.setHeader("Content-Security-Policy", "sandbox");
                }
                return true;
            }
        }).addPathPatterns("/runs/**");
    }
}
