package com.bebone.procurement.common;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;

@ConfigurationProperties(prefix = "bebone.procurement")
public class ProcurementProperties {
    private String operatingCurrency = "UGX";
    private BigDecimal taxRatePercent = BigDecimal.ZERO;
    private BigDecimal highValueThreshold = new BigDecimal("100000000");
    private boolean allowDirectPurchase = true;
    private boolean allowOverDeliveryOverride = true;
    private boolean allowPostedGrnReversal = true;

    public String getOperatingCurrency() { return operatingCurrency; }
    public void setOperatingCurrency(String operatingCurrency) { this.operatingCurrency = operatingCurrency; }
    public BigDecimal getTaxRatePercent() { return taxRatePercent; }
    public void setTaxRatePercent(BigDecimal taxRatePercent) { this.taxRatePercent = taxRatePercent; }
    public BigDecimal getHighValueThreshold() { return highValueThreshold; }
    public void setHighValueThreshold(BigDecimal highValueThreshold) { this.highValueThreshold = highValueThreshold; }
    public boolean isAllowDirectPurchase() { return allowDirectPurchase; }
    public void setAllowDirectPurchase(boolean allowDirectPurchase) { this.allowDirectPurchase = allowDirectPurchase; }
    public boolean isAllowOverDeliveryOverride() { return allowOverDeliveryOverride; }
    public void setAllowOverDeliveryOverride(boolean allowOverDeliveryOverride) { this.allowOverDeliveryOverride = allowOverDeliveryOverride; }
    public boolean isAllowPostedGrnReversal() { return allowPostedGrnReversal; }
    public void setAllowPostedGrnReversal(boolean allowPostedGrnReversal) { this.allowPostedGrnReversal = allowPostedGrnReversal; }
}
