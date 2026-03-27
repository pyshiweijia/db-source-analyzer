package com.dbanalyzer.model;

public class Relationship {
    private final ColumnMeta source;
    private final ColumnMeta target;
    private final long sourceDistinct;
    private final long targetDistinct;
    private final long overlap;
    private final double sourceCoverage;
    private final double targetCoverage;
    private final String confidence;
    private final double score;
    private final String rationale;

    public Relationship(ColumnMeta source, ColumnMeta target,
                        long sourceDistinct, long targetDistinct, long overlap,
                        double sourceCoverage, double targetCoverage,
                        String confidence, double score, String rationale) {
        this.source = source;
        this.target = target;
        this.sourceDistinct = sourceDistinct;
        this.targetDistinct = targetDistinct;
        this.overlap = overlap;
        this.sourceCoverage = sourceCoverage;
        this.targetCoverage = targetCoverage;
        this.confidence = confidence;
        this.score = score;
        this.rationale = rationale;
    }

    public ColumnMeta getSource() { return source; }
    public ColumnMeta getTarget() { return target; }
    public long getSourceDistinct() { return sourceDistinct; }
    public long getTargetDistinct() { return targetDistinct; }
    public long getOverlap() { return overlap; }
    public double getSourceCoverage() { return sourceCoverage; }
    public double getTargetCoverage() { return targetCoverage; }
    public String getConfidence() { return confidence; }
    public double getScore() { return score; }
    public String getRationale() { return rationale; }
}
