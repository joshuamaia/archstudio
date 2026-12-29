package br.com.archstudio.advisor.application.port.out;

import br.com.archstudio.advisor.application.port.in.AdviseArchitecture.DecisionDraft;
import br.com.archstudio.advisor.application.port.in.AdviseArchitecture.TriggerDraft;

import java.util.Map;
import java.util.UUID;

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
              "tradeOffs":{"type":"string"},
              "assumptions":{"type":"array","items":{"type":"string"}},
              "constraints":{"type":"array","items":{"type":"string"}},
              "validationCriteria":{"type":"array","items":{"type":"string"}}},
             "required":["title","context","problem","alternatives","decision","justification",
              "positiveConsequences","negativeConsequences","tradeOffs","assumptions"]}""";

    /** Conditions that the model can express. Types that need an exact identifier of a connection are left out. */
    String TRIGGER_SCHEMA = """
            {"type":"object","properties":{"triggers":{"type":"array","maxItems":6,"items":{"type":"object","properties":{
              "type":{"type":"string","enum":["TECHNOLOGY_CHANGED","COMPONENT_REMOVED","DEPENDENCY_ADDED","PROTOCOL_CHANGED",
                "COMMUNICATION_STYLE_CHANGED","DATABASE_CHANGED","SCALING_STRATEGY_CHANGED","SERVICE_ADDED","PROVIDER_CHANGED",
                "REQUIREMENTS_CHANGED","NEW_SINGLE_POINT_OF_FAILURE","INSTANCES","COUPLING","INDICATOR","SIMULATION"]},
              "component":{"type":"string"},"failingComponent":{"type":"string"},
              "indicator":{"type":"string","enum":["","resilience","dependencyRisk","blastRadius","faultTolerance",
                "redundancy","recoveryReadiness","cascadingRisk"]},
              "operator":{"type":"string","enum":["GT","GTE","LT","LTE","EQ","NEQ"]},
              "value":{"type":"string"},"severity":{"type":"string","enum":["CRITICAL","HIGH","MEDIUM","LOW"]},
              "reason":{"type":"string"}},"required":["type","severity","reason"]}}},"required":["triggers"]}""";

    DecisionDraft parse(String json, String model);

    /** @param components component codes used in the context */
    TriggerDraft parseTriggers(String json, Map<String, UUID> components, String model);
}
