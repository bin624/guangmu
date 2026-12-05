package com.github.catvod.net;

import android.net.Uri;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import okhttp3.Call;
import okhttp3.FormBody;
import okhttp3.Headers;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

public final class OkHttp {
    private static final OkHttp INSTANCE = new OkHttp();
    private volatile OkHttpClient client;
    private OkHttp() {}
    public static OkHttp get() { return INSTANCE; }
    public static OkHttpClient client() {
        if (INSTANCE.client == null) synchronized (INSTANCE) {
            if (INSTANCE.client == null) INSTANCE.client = new OkHttpClient.Builder()
                .connectTimeout(30, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS).followRedirects(true).build();
        }
        return INSTANCE.client;
    }
    public static OkHttpClient noRedirect(int timeout) {
        return client().newBuilder().connectTimeout(timeout, TimeUnit.MILLISECONDS)
            .readTimeout(timeout, TimeUnit.MILLISECONDS).writeTimeout(timeout, TimeUnit.MILLISECONDS)
            .followRedirects(false).followSslRedirects(false).build();
    }
    public static OkHttpClient client(boolean redirect, int timeout) {
        return redirect ? client(timeout) : noRedirect(timeout);
    }
    public static OkHttpClient client(int timeout) {
        return client().newBuilder().connectTimeout(timeout, TimeUnit.MILLISECONDS)
            .readTimeout(timeout, TimeUnit.MILLISECONDS).writeTimeout(timeout, TimeUnit.MILLISECONDS).build();
    }
    public static String string(String url) {
        try {
            Response response = newCall(url).execute();
            try { return response.body() == null ? "" : response.body().string(); }
            finally { response.close(); }
        } catch (Exception e) { return ""; }
    }
    public static Call newCall(String url) {
        Uri uri = Uri.parse(url);
        Request.Builder builder = new Request.Builder().url(url);
        if (uri.getUserInfo() != null) builder.header("Authorization", com.github.catvod.utils.Util.basic(uri));
        return client().newCall(builder.build());
    }
    public static Call newCall(OkHttpClient client, String url) { return client.newCall(new Request.Builder().url(url).build()); }
    public static Call newCall(OkHttpClient client, String url, Headers headers) { return client.newCall(new Request.Builder().url(url).headers(headers).build()); }
    public static Call newCall(OkHttpClient client, String url, RequestBody body) { return client.newCall(new Request.Builder().url(url).post(body).build()); }
    public static Call newCall(String url, Headers headers) { return client().newCall(new Request.Builder().url(url).headers(headers).build()); }
    public static Call newCall(String url, Headers headers, HashMap<String,String> params) {
        HttpUrl.Builder b = HttpUrl.get(url).newBuilder();
        if (params != null) for (Map.Entry<String,String> e : params.entrySet()) b.addQueryParameter(e.getKey(), e.getValue());
        return client().newCall(new Request.Builder().url(b.build()).headers(headers).build());
    }
    public static Call newCall(String url, Headers headers, RequestBody body) {
        return client().newCall(new Request.Builder().url(url).headers(headers).post(body).build());
    }
    public static FormBody toBody(HashMap<String,String> params) {
        FormBody.Builder b = new FormBody.Builder();
        if (params != null) for (Map.Entry<String,String> e : params.entrySet()) b.add(e.getKey(), e.getValue());
        return b.build();
    }
    public void setProxy(String ignored) { client = null; }
    public void setDoh(com.github.tvbox.osc.bean.Doh ignored) { client = null; }
}
