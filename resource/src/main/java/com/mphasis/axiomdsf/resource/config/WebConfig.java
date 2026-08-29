package com.mphasis.axiomdsf.resource.config;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.TimeUnit;

import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.PathResourceResolver;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/**")
                .allowedOrigins("http://localhost:4200", "http://localhost:8080")
                .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                .allowCredentials(true);
    }

    /**
     * Static resources plus the SPA fallback.
     *
     * <p>TWO problems are solved here, both of which had bitten before:
     *
     * <p><b>1. Unknown paths must reach the SPA, not a Whitelabel 404.</b>
     * The previous version enumerated every client route in a controller. Every
     * time the Angular router changed, a forgotten entry 404'd on refresh or on
     * a pasted link — invisible during in-app navigation. This resolver instead
     * serves {@code index.html} for anything that is not a real file, so old
     * bookmarks like {@code /dashboard} land in the app and the client router
     * redirects them. REST controllers are unaffected: an @RequestMapping always
     * wins over a resource handler, so only genuinely unmapped paths fall here.
     *
     * <p><b>2. index.html must never be cached.</b> Angular emits hashed bundles
     * but a plain index that references them. A cached index keeps requesting
     * the OLD hash, so a redeploy looks like it never happened and the user has
     * to hard-reload. index.html is {@code no-store}; the hashed assets beside
     * it are immutable for a year.
     */
    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        // Content-hashed build output — safe to cache hard.
        registry.addResourceHandler("/*.js", "/*.css", "/*.woff2", "/*.woff", "/*.ico")
                .addResourceLocations("classpath:/static/")
                .setCacheControl(CacheControl.maxAge(365, TimeUnit.DAYS).cachePublic().immutable());

        // Everything else: real file if it exists, otherwise the SPA shell.
        registry.addResourceHandler("/**")
                .addResourceLocations("classpath:/static/")
                .setCacheControl(CacheControl.noStore().mustRevalidate())
                .resourceChain(false)
                .addResolver(new SpaFallbackResolver());
    }

    /** Serves the requested file, or index.html when it is a client route. */
    static class SpaFallbackResolver extends PathResourceResolver {
        private static final Resource INDEX = new ClassPathResource("/static/index.html");

        /** Paths owned by the server; never rewrite these to the SPA shell. */
        private static final List<String> SERVER_PREFIXES = List.of(
                "api/", "workspace/", "workspaces/create/api", "workflow/", "requirement/",
                "userstory/", "api-docs", "swagger-ui", "actuator/", "error");

        @Override
        protected Resource getResource(String path, Resource location) throws IOException {
            Resource requested = location.createRelative(path);
            if (requested.exists() && requested.isReadable()) {
                return requested;
            }
            // A missing file with an extension is a genuine 404 (a stale asset),
            // not a client route — returning index.html there would hand the
            // browser HTML where it expected JS and fail confusingly.
            String last = path.contains("/") ? path.substring(path.lastIndexOf('/') + 1) : path;
            if (last.contains(".")) return null;

            for (String p : SERVER_PREFIXES) {
                if (path.startsWith(p)) return null;
            }
            return INDEX;
        }
    }
}
