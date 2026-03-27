package com.dbanalyzer.model;

import java.util.ArrayList;
import java.util.List;

public class ColumnProfile {
    private long nonNullCount;
    private long distinctCount;
    private String minValue;
    private String maxValue;
    private List<ValueCount> topValues = new ArrayList<>();
    private List<String> sampleValues = new ArrayList<>();

    public record ValueCount(String value, long count) {}

    public long getNonNullCount() { return nonNullCount; }
    public void setNonNullCount(long v) { this.nonNullCount = v; }
    public long getDistinctCount() { return distinctCount; }
    public void setDistinctCount(long v) { this.distinctCount = v; }
    public String getMinValue() { return minValue; }
    public void setMinValue(String v) { this.minValue = v; }
    public String getMaxValue() { return maxValue; }
    public void setMaxValue(String v) { this.maxValue = v; }
    public List<ValueCount> getTopValues() { return topValues; }
    public void setTopValues(List<ValueCount> v) { this.topValues = v; }
    public List<String> getSampleValues() { return sampleValues; }
    public void setSampleValues(List<String> v) { this.sampleValues = v; }
}
