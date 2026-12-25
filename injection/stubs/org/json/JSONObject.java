package org.json;
public class JSONObject {
    public JSONObject(String json) throws JSONException {}
    public native JSONObject put(String name, Object value) throws JSONException;
    public native JSONArray optJSONArray(String name);
}
