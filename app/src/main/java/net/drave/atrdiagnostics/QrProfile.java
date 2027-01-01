package net.drave.atrdiagnostics;

import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class QrProfile {
    public final String ssid, password, mac, model, action, security;
    private QrProfile(Map<String,String> q) {
        ssid=q.getOrDefault("ssid",""); password=q.getOrDefault("pwd","");
        mac=q.getOrDefault("mac",""); model=q.getOrDefault("modelid","unknown");
        action=q.getOrDefault("action","unknown"); security=q.getOrDefault("auth","WPA2");
        if(ssid.trim().isEmpty()||ssid.getBytes(StandardCharsets.UTF_8).length>32||ssid.matches(".*[\\r\\n\\x00].*"))throw new IllegalArgumentException("SSID missing or invalid");
        if(password.length()<8||password.length()>63)throw new IllegalArgumentException("Unsupported password format");
        if(!mac.isEmpty()&&!mac.matches("(?i)([0-9a-f]{2}:){5}[0-9a-f]{2}"))throw new IllegalArgumentException("Invalid device address");
        String sec=security.toLowerCase(Locale.US);
        if(!(sec.equals("wpa2")||sec.equals("wpa2-psk")||sec.equals("wpa")))throw new IllegalArgumentException("Unsupported network security");
    }
    /**
     * Moto Morini's own form, "…?Wifi=NAME#PASSWORD#ADDRESS&MachineID=…": the '#' make it no proper web address, so it is
     * cut up by hand. Null when the code isn't of that form. As only its outline is known to us, a last part that isn't a
     * device address is left out rather than refused, and the machine's number is never used as its name.
     */
    private static QrProfile hashed(String raw) throws Exception {
        int query=raw.indexOf('?');if(query<0)return null;
        for(String part:raw.substring(query+1).split("&")) {
            if(!part.regionMatches(true,0,"wifi=",0,5))continue;
            String value=part.substring(5);try{value=URLDecoder.decode(value.replace("+","%2B"),"UTF-8");}catch(IllegalArgumentException plain){/* a '%' of the password's own */}
            int first=value.indexOf('#'),last=value.lastIndexOf('#');if(first<0)continue;String address=last>first?value.substring(last+1).replaceAll("[:-]",""):"";
            Map<String,String> q=new HashMap<>();q.put("ssid",value.substring(0,first));q.put("pwd",last>first?value.substring(first+1,last):value.substring(first+1));
            if(address.matches("[0-9a-fA-F]{12}"))q.put("mac",address.replaceAll("(..)(?!$)","$1:"));
            if(raw.toLowerCase(Locale.ROOT).contains("motomorini"))q.put("modelid","Moto Morini");
            return new QrProfile(q);
        }
        return null;
    }
    public static QrProfile parse(String raw) throws Exception {
        if(raw==null||raw.length()>8192)throw new IllegalArgumentException("Missing or oversized QR");
        if(raw.matches("(?is)\\s*https?://.*")){QrProfile hashed=hashed(raw.trim());if(hashed!=null)return hashed;}
        URI uri=new URI(raw.trim());
        if(!"http".equalsIgnoreCase(uri.getScheme())&&!"https".equalsIgnoreCase(uri.getScheme()))throw new IllegalArgumentException("Expected dashboard pairing URL");
        Map<String,String> params=new HashMap<>();
        if(uri.getRawQuery()!=null)for(String part:uri.getRawQuery().split("&")) {
            String[] pair=part.split("=",2);
            String key=URLDecoder.decode(pair[0],"UTF-8");
            if(params.containsKey(key))throw new IllegalArgumentException("Duplicate QR parameter");
            params.put(key,pair.length==2?URLDecoder.decode(pair[1],"UTF-8"):"");
        }
        return new QrProfile(params);
    }
}
