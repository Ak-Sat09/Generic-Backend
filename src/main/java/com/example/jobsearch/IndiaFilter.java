package com.example.jobsearch;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Keeps only jobs in India. Uses job_country when JSearch gives it; otherwise the location text.
 * When it cannot tell, it keeps the job.
 */
final class IndiaFilter {

    private static final Pattern INDIA = Pattern.compile("\\b(india|delhi|new delhi|noida|greater noida|gurgaon|gurugram|ghaziabad|faridabad"
            + "|bengaluru|bangalore|mumbai|navi mumbai|thane|pune|hyderabad|chennai|kolkata|ahmedabad|jaipur|chandigarh|mohali"
            + "|lucknow|indore|kochi|cochin|coimbatore|thiruvananthapuram|trivandrum|bhubaneswar|nagpur|surat|vadodara"
            + "|visakhapatnam|mysuru|mysore|uttar pradesh|haryana|maharashtra|karnataka|telangana|tamil nadu|west bengal"
            + "|gujarat|rajasthan|kerala|punjab|odisha|madhya pradesh|andhra pradesh|uttarakhand|bihar|jharkhand|goa)\\b");
    private static final Pattern ABROAD = Pattern.compile("\\b(united states|usa|united kingdom|uk|england|canada|australia|germany"
            + "|singapore|united arab emirates|uae|dubai|abu dhabi|saudi arabia|qatar|kuwait|oman|bahrain|netherlands|ireland"
            + "|france|philippines|pakistan|bangladesh|sri lanka|nepal|malaysia|japan|new zealand|south africa|poland|spain"
            + "|italy|mexico|brazil|switzerland|sweden|belgium|israel|egypt|vietnam|indonesia|thailand|hong kong|china)\\b");
    /** "Chicago, IL": a US state code at the end. Only checked after the India check. */
    private static final Pattern US_STATE = Pattern.compile(",\\s*(AL|AK|AZ|AR|CA|CO|CT|DE|FL|GA|HI|ID|IL|IN|IA|KS|KY|LA|ME|MD|MA|MI|MN"
            + "|MS|MO|MT|NE|NV|NH|NJ|NM|NY|NC|ND|OH|OK|OR|PA|RI|SC|SD|TN|TX|UT|VT|VA|WA|WV|WI|WY|DC)\\s*$");

    private IndiaFilter() {
    }

    /** True to keep the job. */
    static boolean isIndia(String country, String location) {
        if (country != null && !country.isBlank()) {
            return country.trim().equalsIgnoreCase("IN");
        }
        if (location == null || location.isBlank()) return true;
        String l = location.toLowerCase(Locale.ROOT);
        if (INDIA.matcher(l).find()) return true;
        if (ABROAD.matcher(l).find() || US_STATE.matcher(location).find()) return false;
        return true;
    }
}
