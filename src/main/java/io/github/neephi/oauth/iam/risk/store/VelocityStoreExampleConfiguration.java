package io.github.neephi.oauth.iam.risk.store;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import io.github.neephi.iamrisk.core.RiskVelocityStore;
import io.github.neephi.iamrisk.elasticsearch.ElasticsearchVelocityStore;
import io.github.neephi.iamrisk.jdbc.JdbcVelocityStore;
import io.github.neephi.iamrisk.lucene.LuceneVelocityStore;
import io.github.neephi.iamrisk.mongodb.MongoVelocityStore;
import io.github.neephi.iamrisk.opensearch.OpenSearchVelocityStore;
import io.github.neephi.iamrisk.redis.RedisVelocityStore;
import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

@Configuration
@Profile("storage-demo")
public class VelocityStoreExampleConfiguration {

    @Bean("storageDemoDedupAndWindowScript")
    @ConditionalOnProperty(name = "iam.risk.velocity-store", havingValue = "redis")
    RedisScript<List> dedupAndWindowScript() {
        DefaultRedisScript<List> script = new DefaultRedisScript<>();
        script.setLocation(new ClassPathResource("iam-risk/redis/dedup-and-window.lua"));
        script.setResultType(List.class);
        return script;
    }

    @Bean("storageDemoCountWindowScript")
    @ConditionalOnProperty(name = "iam.risk.velocity-store", havingValue = "redis")
    RedisScript<Long> countWindowScript() {
        DefaultRedisScript<Long> script = new DefaultRedisScript<>();
        script.setLocation(new ClassPathResource("iam-risk/redis/count-window.lua"));
        script.setResultType(Long.class);
        return script;
    }

    @Bean
    @ConditionalOnProperty(name = "iam.risk.velocity-store", havingValue = "redis")
    RiskVelocityStore redisVelocityStore(
            StringRedisTemplate redis,
            @Qualifier("storageDemoDedupAndWindowScript") RedisScript<List> dedupAndWindowScript,
            @Qualifier("storageDemoCountWindowScript") RedisScript<Long> countWindowScript,
            @Value("${iam.risk.store.redis.hmac-secret}") String hmacSecret) {
        return new RedisVelocityStore(redis, dedupAndWindowScript, countWindowScript, hmacSecret);
    }

    @Bean
    @ConditionalOnProperty(name = "iam.risk.velocity-store", havingValue = "mysql")
    RiskVelocityStore mysqlVelocityStore(
            @Value("${iam.risk.store.mysql.url}") String url,
            @Value("${iam.risk.store.mysql.username}") String username,
            @Value("${iam.risk.store.mysql.password}") String password) {
        return new JdbcVelocityStore(dataSource(url, username, password));
    }

    @Bean
    @ConditionalOnProperty(name = "iam.risk.velocity-store", havingValue = "postgresql")
    RiskVelocityStore postgresqlVelocityStore(
            @Value("${iam.risk.store.postgresql.url}") String url,
            @Value("${iam.risk.store.postgresql.username}") String username,
            @Value("${iam.risk.store.postgresql.password}") String password) {
        return new JdbcVelocityStore(dataSource(url, username, password));
    }

    @Bean
    @ConditionalOnProperty(name = "iam.risk.velocity-store", havingValue = "sqlite")
    RiskVelocityStore sqliteVelocityStore(@Value("${iam.risk.store.sqlite.url}") String url) {
        return new JdbcVelocityStore(dataSource(url, "", ""));
    }

    @Bean(destroyMethod = "close")
    @ConditionalOnProperty(name = "iam.risk.velocity-store", havingValue = "mongodb")
    MongoClient storageDemoMongoClient(@Value("${iam.risk.store.mongodb.uri}") String uri) {
        return MongoClients.create(uri);
    }

    @Bean
    @ConditionalOnProperty(name = "iam.risk.velocity-store", havingValue = "mongodb")
    RiskVelocityStore mongodbVelocityStore(
            MongoClient storageDemoMongoClient,
            @Value("${iam.risk.store.mongodb.database}") String database) {
        return new MongoVelocityStore(storageDemoMongoClient, database);
    }

    @Bean
    @ConditionalOnProperty(name = "iam.risk.velocity-store", havingValue = "elasticsearch")
    RiskVelocityStore elasticsearchVelocityStore(
            @Value("${iam.risk.store.elasticsearch.endpoint}") URI endpoint,
            @Value("${iam.risk.store.elasticsearch.index}") String index,
            @Value("${iam.risk.store.elasticsearch.username:}") String username,
            @Value("${iam.risk.store.elasticsearch.password:}") String password) {
        return searchStore(endpoint, index, username, password, true);
    }

    @Bean
    @ConditionalOnProperty(name = "iam.risk.velocity-store", havingValue = "opensearch")
    RiskVelocityStore opensearchVelocityStore(
            @Value("${iam.risk.store.opensearch.endpoint}") URI endpoint,
            @Value("${iam.risk.store.opensearch.index}") String index,
            @Value("${iam.risk.store.opensearch.username:}") String username,
            @Value("${iam.risk.store.opensearch.password:}") String password) {
        return searchStore(endpoint, index, username, password, false);
    }

    @Bean(destroyMethod = "close")
    @ConditionalOnProperty(name = "iam.risk.velocity-store", havingValue = "lucene")
    LuceneVelocityStore luceneVelocityStore(@Value("${iam.risk.store.lucene.directory}") Path directory) {
        return new LuceneVelocityStore(directory);
    }

    private static DriverManagerDataSource dataSource(String url, String username, String password) {
        DriverManagerDataSource dataSource = new DriverManagerDataSource();
        dataSource.setUrl(url);
        dataSource.setUsername(username);
        dataSource.setPassword(password);
        return dataSource;
    }

    private static RiskVelocityStore searchStore(
            URI endpoint, String index, String username, String password, boolean elasticsearch) {
        if (username.isBlank() != password.isBlank()) {
            throw new IllegalArgumentException("Both search username and password must be configured together");
        }
        if (username.isBlank()) {
            return elasticsearch
                    ? new ElasticsearchVelocityStore(endpoint, index)
                    : new OpenSearchVelocityStore(endpoint, index);
        }
        return elasticsearch
                ? new ElasticsearchVelocityStore(endpoint, index, username, password)
                : new OpenSearchVelocityStore(endpoint, index, username, password);
    }
}