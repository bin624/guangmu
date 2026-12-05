package com.github.tvbox.osc.bean;

import java.net.InetAddress;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class Doh {
    private String name = "";
    private String url = "";
    private List<String> ips = new ArrayList<>();
    public Doh name(String value) { name = value == null ? "" : value; return this; }
    public Doh url(String value) { url = value == null ? "" : value; return this; }
    public String getName() { return name; }
    public String getUrl() { return url; }
    public List<String> getIps() { return ips == null ? Collections.emptyList() : ips; }
    public List<InetAddress> getHosts() {
        try {
            List<InetAddress> result = new ArrayList<>();
            for (String ip : getIps()) result.add(InetAddress.getByName(ip));
            return result.isEmpty() ? null : result;
        } catch (Exception e) { return null; }
    }
}
