package com.bebone.reporting;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "bebone.localization")
public class LocalizationProperties {
    private String timezone = "Africa/Kampala";
    private String currency = "UGX";
    private String dateFormat = "yyyy-MM-dd";
    private String locale = "en-UG";

    public String getTimezone() { return timezone; }
    public void setTimezone(String timezone) { this.timezone = timezone; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public String getDateFormat() { return dateFormat; }
    public void setDateFormat(String dateFormat) { this.dateFormat = dateFormat; }
    public String getLocale() { return locale; }
    public void setLocale(String locale) { this.locale = locale; }
}
