package com.bebone.sales.common;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;

@ConfigurationProperties(prefix = "bebone.sales")
public class SalesProperties {
    private String operatingCurrency = "UGX";
    private BigDecimal taxRatePercent = BigDecimal.ZERO;
    private BigDecimal approvalThreshold = new BigDecimal("100000000");
    private boolean allowNegativeStock = false;

    public String getOperatingCurrency() { return operatingCurrency; }
    public void setOperatingCurrency(String operatingCurrency) { this.operatingCurrency = operatingCurrency; }
    public BigDecimal getTaxRatePercent() { return taxRatePercent; }
    public void setTaxRatePercent(BigDecimal taxRatePercent) { this.taxRatePercent = taxRatePercent; }
    public BigDecimal getApprovalThreshold() { return approvalThreshold; }
    public void setApprovalThreshold(BigDecimal approvalThreshold) { this.approvalThreshold = approvalThreshold; }
    public boolean isAllowNegativeStock() { return allowNegativeStock; }
    public void setAllowNegativeStock(boolean allowNegativeStock) { this.allowNegativeStock = allowNegativeStock; }
}
