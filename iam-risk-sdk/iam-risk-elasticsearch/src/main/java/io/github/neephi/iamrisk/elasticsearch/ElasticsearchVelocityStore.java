package io.github.neephi.iamrisk.elasticsearch;

import io.github.neephi.iamrisk.search.SearchVelocityStore;
import java.net.URI;

/** Elasticsearch-specific entry point for the shared search-store implementation. */
public final class ElasticsearchVelocityStore extends SearchVelocityStore {

    public ElasticsearchVelocityStore(URI endpoint, String indexName) {
        super(endpoint, indexName);
    }

    public ElasticsearchVelocityStore(URI endpoint, String indexName, String username, String password) {
        super(endpoint, indexName, username, password);
    }
}