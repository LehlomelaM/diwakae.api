package co.za.diwakae.contact;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Applies the contact body-size guard to {@code /api/contact} only, leaving every other endpoint's
 * request handling untouched.
 */
@Configuration
public class ContactWebConfig implements WebMvcConfigurer {

    private final ContactRequestSizeInterceptor requestSizeInterceptor;

    public ContactWebConfig(ContactRequestSizeInterceptor requestSizeInterceptor) {
        this.requestSizeInterceptor = requestSizeInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(requestSizeInterceptor).addPathPatterns("/api/contact");
    }
}
