package dev.eloadoa.hub.common;

import java.util.regex.Pattern;

public final class HubConfig {
    private static final Pattern SERVER=Pattern.compile("[A-Za-z0-9_-]{1,64}");
    private HubConfig(){}
    public static String serverName(String value){
        if(value==null||!SERVER.matcher(value).matches())throw new IllegalArgumentException("Invalid backend key");
        return value;
    }
}
