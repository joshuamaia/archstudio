package br.com.archstudio.exchange.infrastructure.adapter.out.schema;

import br.com.archstudio.exchange.application.port.out.DocumentParser;
import br.com.archstudio.exchange.domain.model.ArchitectureDocument;
import br.com.archstudio.shared.domain.exception.DomainException;
import com.networknt.schema.Error;
import com.networknt.schema.InputFormat;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.stream.Collectors;

@Component
class JsonSchemaDocumentParser implements DocumentParser {

    private final JsonMapper json;
    private final Schema schema;

    JsonSchemaDocumentParser(JsonMapper json) throws IOException {
        this.json = json;
        try (InputStream in = new ClassPathResource("schema/architecture-1.0.schema.json").getInputStream()) {
            this.schema = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12)
                    .getSchema(in, InputFormat.JSON);
        }
    }

    @Override
    public ArchitectureDocument parse(String content) {
        try {
            JsonNode tree = json.readTree(content);
            List<Error> errors = schema.validate(tree);
            if (!errors.isEmpty()) {
                throw DomainException.invalid("schema-violation", errors.stream().limit(5)
                        .map(e -> e.getInstanceLocation() + ": " + e.getMessage()).collect(Collectors.joining("; ")));
            }
            return json.treeToValue(tree, ArchitectureDocument.class);
        } catch (JacksonException e) {
            throw DomainException.invalid("invalid-json", "The file is not valid JSON");
        }
    }
}
