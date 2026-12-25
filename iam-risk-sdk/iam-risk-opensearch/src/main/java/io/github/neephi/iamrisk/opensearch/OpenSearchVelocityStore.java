package io.github.neephi.iamrisk.opensearch;

import io.github.neephi.iamrisk.search.SearchVelocityStore;
import java.net.URI;

/** OpenSearch-specific entry point for the shared search-store implementation. */
public final class OpenSearchVelocityStore extends SearchVelocityStore {

    public OpenSearchVelocityStore(URI endpoint, String indexName) {
        super(endpoint, indexName);
    }

    public OpenSearchVelocityStore(URI endpoint, String indexName, String username, String password) {
        super(endpoint, indexName, username, password);
    }
}