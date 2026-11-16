package com.shop.order.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shop.order.dto.OrderResponse;
import org.springframework.boot.autoconfigure.cache.RedisCacheManagerBuilderCustomizer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.cache.interceptor.LoggingCacheErrorHandler;
import org.springframework.cache.jcache.config.JCacheConfigurer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.serializer.Jackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext.SerializationPair;

import java.time.Duration;

/**
 * Redis based cache for faster order lookups. Values expire after 10 minutes
 * and evictions wait for the database commit.
 */
@Configuration
@EnableCaching
public class RedisCacheConfig implements JCacheConfigurer {

    public static final String ORDERS = "orders";

    @Bean
    RedisCacheManagerBuilderCustomizer ordersCache(ObjectMapper objectMapper) {
        final var json = new Jackson2JsonRedisSerializer<>(objectMapper
                , OrderResponse.class);

        return builder -> builder
                .transactionAware() // puts/evicts inside a transaction run only after commit.
                .withCacheConfiguration(ORDERS
                        , RedisCacheConfiguration.defaultCacheConfig()
                                                 .entryTtl(Duration.ofMinutes(10))
                                                 .disableCachingNullValues()
                                                 .computePrefixWith(cache -> "order-service:" + cache + ":")
                                                 .serializeValuesWith(SerializationPair.fromSerializer(json)));
    }

    /**
     * Redis errors are logged and treated as a cache miss, so a Redis outage
     * never fails a request.
     */
    @Override
    public CacheErrorHandler errorHandler() {
        return new LoggingCacheErrorHandler();
    }
}
