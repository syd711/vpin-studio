package de.mephisto.vpin.server.security;

import de.mephisto.vpin.server.games.UnpackProgressInterceptor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.AsyncSupportConfigurer;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.PathMatchConfigurer;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.util.UrlPathHelper;

import de.mephisto.vpin.restclient.JsonArgResolver;

/**
 *
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {
  private final static Logger LOG = LoggerFactory.getLogger(WebConfig.class);

  @Value("${server.debug.enabled}")
  private boolean debugMode;

   //No Longer needed? Claude says- Spring Boot 3+/4+ defaults to PathPatternParser which handles semicolons fine without explicit config.
    //setURLPathHelper is deprecated and marked for removal
//    @Override
//  public void configurePathMatch(PathMatchConfigurer configurer) {
//    UrlPathHelper urlPathHelper = new UrlPathHelper();
//    urlPathHelper.setRemoveSemicolonContent(false);
//    configurer.setUrlPathHelper(urlPathHelper);
//  }

  @Autowired
  private UnpackProgressInterceptor unpackProgressInterceptor;

  @Override
  public void addInterceptors(InterceptorRegistry registry) {
    registry.addInterceptor(unpackProgressInterceptor);
  }

  @Override
  public void addCorsMappings(CorsRegistry registry) {
    registry.addMapping("/**")
        .allowedOrigins("*")
        .allowCredentials(false)
        .allowedMethods("*");
  }

  @Bean
  public ThreadPoolTaskExecutor mvcTaskExecutor() {
    ThreadPoolTaskExecutor taskExecutor = new ThreadPoolTaskExecutor();
    taskExecutor.setCorePoolSize(10);
    taskExecutor.setMaxPoolSize(10);
    return taskExecutor;
  }

  public void configureAsyncSupport(AsyncSupportConfigurer configurer) {
    configurer.setTaskExecutor(mvcTaskExecutor());
  }

  @Override
  public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
    JsonArgResolver jsonArgResolver = new JsonArgResolver();
    resolvers.add(jsonArgResolver);
  }
}