using System;
using System.Globalization;
using Windows.Data.Json;

namespace Vynk.Windows.Common
{
    /// <summary>Small helpers around Windows.Data.Json.</summary>
    public static class JsonX
    {
        public static JsonObject ParseObject(string text)
        {
            if (string.IsNullOrWhiteSpace(text)) return null;
            try { return JsonObject.Parse(text); }
            catch { return null; }
        }

        public static JsonArray ParseArray(string text)
        {
            if (string.IsNullOrWhiteSpace(text)) return null;
            try { return JsonArray.Parse(text); }
            catch { return null; }
        }

        public static IJsonValue Value(JsonObject o, string key)
        {
            if (o == null || !o.ContainsKey(key)) return null;
            IJsonValue v = o[key];
            if (v == null || v.ValueType == JsonValueType.Null) return null;
            return v;
        }

        public static string Str(JsonObject o, string key, string fallback = null)
        {
            IJsonValue v = Value(o, key);
            if (v != null && v.ValueType == JsonValueType.String)
            {
                try { return v.GetString(); }
                catch { return fallback; }
            }
            return fallback;
        }

        public static bool Bool(JsonObject o, string key, bool fallback = false)
        {
            IJsonValue v = Value(o, key);
            if (v != null && v.ValueType == JsonValueType.Boolean)
            {
                try { return v.GetBoolean(); }
                catch { return fallback; }
            }
            return fallback;
        }

        public static bool? BoolOrNull(JsonObject o, string key)
        {
            IJsonValue v = Value(o, key);
            if (v != null && v.ValueType == JsonValueType.Boolean)
            {
                try { return v.GetBoolean(); }
                catch { return null; }
            }
            return null;
        }

        public static double Num(JsonObject o, string key, double fallback = 0)
        {
            IJsonValue v = Value(o, key);
            if (v != null && v.ValueType == JsonValueType.Number)
            {
                try { return v.GetNumber(); }
                catch { return fallback; }
            }
            return fallback;
        }

        public static int Int(JsonObject o, string key, int fallback = 0)
        {
            return (int)Math.Round(Num(o, key, fallback));
        }

        public static long Long(JsonObject o, string key, long fallback = 0)
        {
            return (long)Math.Round(Num(o, key, fallback));
        }

        public static JsonObject Obj(JsonObject o, string key)
        {
            IJsonValue v = Value(o, key);
            if (v != null && v.ValueType == JsonValueType.Object)
            {
                try { return v.GetObject(); }
                catch { return null; }
            }
            return null;
        }

        public static JsonArray Arr(JsonObject o, string key)
        {
            IJsonValue v = Value(o, key);
            if (v != null && v.ValueType == JsonValueType.Array)
            {
                try { return v.GetArray(); }
                catch { return null; }
            }
            return null;
        }

        public static DateTimeOffset Ts(JsonObject o, string key)
        {
            return ParseTs(Str(o, key));
        }

        public static DateTimeOffset ParseTs(string s)
        {
            if (string.IsNullOrEmpty(s)) return DateTimeOffset.MinValue;
            DateTimeOffset d;
            if (DateTimeOffset.TryParse(s, CultureInfo.InvariantCulture, DateTimeStyles.AssumeUniversal | DateTimeStyles.AdjustToUniversal, out d))
            {
                return d;
            }
            return DateTimeOffset.MinValue;
        }

        public static string Iso(DateTimeOffset t)
        {
            return t.UtcDateTime.ToString("yyyy-MM-dd'T'HH:mm:ss.fff'Z'", CultureInfo.InvariantCulture);
        }
    }
}
