package org.json;
public class JSONArray {
    public native JSONArray put(int value);
    public native JSONArray put(Object value);
    public native int length();
    public native int getInt(int index) throws JSONException;
    public native String getString(int index) throws JSONException;
    public native JSONArray getJSONArray(int index) throws JSONException;
}
