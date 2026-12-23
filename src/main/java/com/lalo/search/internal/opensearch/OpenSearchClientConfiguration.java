package com.lalo.search.internal.opensearch;

import com.lalo.search.internal.SearchProperties;
import org.apache.hc.client5.http.auth.AuthScope;
import org.apache.hc.client5.http.auth.UsernamePasswordCredentials;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.auth.BasicCredentialsProvider;
import org.apache.hc.client5.http.impl.nio.PoolingAsyncClientConnectionManagerBuilder;
import org.apache.hc.client5.http.ssl.ClientTlsStrategyBuilder;
import org.apache.hc.core5.http.HttpHost;
import org.apache.hc.core5.util.Timeout;
import org.opensearch.client.json.jackson3.JacksonJsonpMapper;
import org.opensearch.client.opensearch.OpenSearchClient;
import org.opensearch.client.transport.OpenSearchTransport;
import org.opensearch.client.transport.httpclient5.ApacheHttpClient5Options;
import org.opensearch.client.transport.httpclient5.ApacheHttpClient5TransportBuilder;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.ssl.SslBundles;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Connects on first use, so the backend also starts while OpenSearch is down. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(SearchProperties.class)
class OpenSearchClientConfiguration {

    @Bean(destroyMethod = "close")
    OpenSearchTransport openSearchTransport(SearchProperties settings, ObjectProvider<SslBundles> bundles) {
        return buildTransport(settings, bundles);
    }

    private static OpenSearchTransport buildTransport(SearchProperties settings, ObjectProvider<SslBundles> bundles) {
        var hosts = settings.uris().stream()
                .map(uri -> new HttpHost(uri.getScheme(), uri.getHost(), uri.getPort()))
                .toArray(HttpHost[]::new);
        var connect = Timeout.of(settings.connectTimeout());
        var longest = Timeout.of(settings.adminTimeout());
        return ApacheHttpClient5TransportBuilder.builder(hosts)
                // The client's own Jackson 3 mapper. The API mapper has other rules for null and unknown fields.
                .setMapper(new JacksonJsonpMapper())
                .setConnectionConfigCallback(
                        connection -> connection.setConnectTimeout(connect).setSocketTimeout(longest))
                .setHttpClientConfigCallback(http -> {
                    if (settings.username() != null) {
                        var credentials = new BasicCredentialsProvider();
                        for (var host : hosts)
                            credentials.setCredentials(
                                    new AuthScope(host),
                                    new UsernamePasswordCredentials(
                                            settings.username(),
                                            settings.password().toCharArray()));
                        http.setDefaultCredentialsProvider(credentials);
                    }
                    if (settings.sslBundle() != null)
                        http.setConnectionManager(PoolingAsyncClientConnectionManagerBuilder.create()
                                .setDefaultConnectionConfig(ConnectionConfig.custom()
                                        .setConnectTimeout(connect)
                                        .setSocketTimeout(longest)
                                        .build())
                                .setTlsStrategy(ClientTlsStrategyBuilder.create()
                                        .setSslContext(bundles.getObject()
                                                .getBundle(settings.sslBundle())
                                                .createSslContext())
                                        .buildAsync())
                                .build());
                    return http;
                })
                .build();
    }

    // A burst of slow searches must not consume the connection slots for indexing.
    @Bean(destroyMethod = "close")
    OpenSearchTransport queryTransport(SearchProperties settings, ObjectProvider<SslBundles> bundles) {
        return buildTransport(settings, bundles);
    }

    /** End-user searches (TRD 11.3). The caller waits, so fail fast. */
    @Bean
    OpenSearchClient searchQueries(
            @Qualifier("queryTransport") OpenSearchTransport transport, SearchProperties settings) {
        return client(transport, settings.connectTimeout(), settings.queryTimeout());
    }

    /** One document from a listener. A slow engine must not hold a listener worker (TRD 4.4). */
    @Bean
    OpenSearchClient searchWrites(
            @Qualifier("openSearchTransport") OpenSearchTransport transport, SearchProperties settings) {
        return client(transport, settings.connectTimeout(), settings.responseTimeout());
    }

    /** Batches, index creation, refresh, counts and delete by query. */
    @Bean
    OpenSearchClient searchAdministration(
            @Qualifier("openSearchTransport") OpenSearchTransport transport, SearchProperties settings) {
        return client(transport, settings.connectTimeout(), settings.adminTimeout());
    }

    private static OpenSearchClient client(
            OpenSearchTransport transport, java.time.Duration connect, java.time.Duration response) {
        return new OpenSearchClient(
                transport,
                ApacheHttpClient5Options.DEFAULT.toBuilder()
                        .setRequestConfig(RequestConfig.custom()
                                .setConnectionRequestTimeout(Timeout.of(connect))
                                .setResponseTimeout(Timeout.of(response))
                                .build())
                        .build());
    }
}
