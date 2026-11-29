package com.offertrust.service.analysis;

import com.offertrust.service.analysis.AnalysisModels.AnalysisInput;
import com.offertrust.service.analysis.AnalysisModels.ProviderResult;

import java.util.Optional;

/** A pluggable Offer Letter extractor / fraud-signal classifier. */
public interface OfferAnalyzer {
    String name();

    boolean isEnabled();

    /** @return empty when the provider failed or returned something unusable (the pipeline then falls through). */
    Optional<ProviderResult> analyze(AnalysisInput input);
}
