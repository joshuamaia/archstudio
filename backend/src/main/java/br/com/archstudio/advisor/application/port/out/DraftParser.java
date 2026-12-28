package br.com.archstudio.advisor.application.port.out;

import br.com.archstudio.advisor.application.port.in.AdviseArchitecture.DecisionDraft;

/** Converts the structured answer of the model into a decision draft, refusing malformed answers. */
public interface DraftParser {

    /** JSON schema enforced by the runtime while generating. */
    String SCHEMA = """
            {"type":"object","properties":{
              "title":{"type":"string"},"context":{"type":"string"},"problem":{"type":"string"},
              "requirements":{"type":"string"},
              "alternatives":{"type":"array","items":{"type":"object","properties":{
                "name":{"type":"string"},"description":{"type":"string"}},"required":["name","description"]}},
              "decision":{"type":"string"},"justification":{"type":"string"},
              "positiveConsequences":{"type":"array","items":{"type":"string"}},
              "negativeConsequences":{"type":"array","items":{"type":"string"}},
              "tradeOffs":{"type":"string"}},
             "required":["title","context","problem","alternatives","decision","justification",
              "positiveConsequences","negativeConsequences","tradeOffs"]}""";

    DecisionDraft parse(String json, String model);
}
