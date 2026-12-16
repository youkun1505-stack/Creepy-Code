package com.creepycode.common.error;

import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.boot.autoconfigure.web.servlet.error.ErrorViewResolver;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.ModelAndView;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CommonErrorViewResolver implements ErrorViewResolver {

    @Override
    public ModelAndView resolveErrorView(HttpServletRequest request, HttpStatus status,
            Map<String, Object> model) {
        String viewName = switch (status) {
            case NOT_FOUND -> "error/404";
            default -> {
                if (status.is4xxClientError()) {
                    yield "error/4xx";
                }
                if (status.is5xxServerError()) {
                    yield "error/5xx";
                }
                yield null;
            }
        };
        return viewName == null ? null : new ModelAndView(viewName, model, status);
    }
}
