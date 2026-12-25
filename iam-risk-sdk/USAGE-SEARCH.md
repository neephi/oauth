# Shared search REST implementation

`iam-risk-search` contains the common Elasticsearch-compatible HTTP implementation used by `iam-risk-elasticsearch` and `iam-risk-opensearch`. It is published as a transitive implementation dependency of those adapters; consuming applications should normally add the provider-specific artifact, not this shared module directly.

See [Elasticsearch usage](USAGE-ELASTICSEARCH.md) or [OpenSearch usage](USAGE-OPENSEARCH.md) for the public entry points, dependency coordinates, configuration, event flow, cleanup, and container-backed tests. This internal support artifact is part of the upcoming SDK `0.3.2-SNAPSHOT` release and is not included in the published `0.3.1` artifacts.