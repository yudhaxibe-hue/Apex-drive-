using System.Text.Json;
using System.Text.Json.Serialization;

namespace ApexDrive.Core.Protocol;

public enum ButtonAction
{
    Press,
    Release,
    Tap,
    Toggle
}

public sealed record ButtonEventMessage(
    int Version,
    string Type,
    ulong SessionId,
    ulong Sequence,
    string ButtonId,
    ButtonAction Action,
    long TimestampMs,
    uint Crc32Value
);

public sealed record TrackpadMessage(
    int Version,
    string Type, // "mouse_move" | "mouse_click" | "mouse_scroll"
    ulong SessionId,
    double Dx,
    double Dy,
    string Button, // "left" | "right" | "middle"
    string Action  // "tap" | "press" | "release"
);

public sealed record WsControlMessage(
    string Type,
    ButtonEventMessage? ButtonEvent = null,
    TrackpadMessage? Trackpad = null,
    string? TransmissionMode = null,
    string? ActionId = null,
    string? Key = null,
    ushort? ScanCode = null,
    bool? Extended = null
);

public sealed record ButtonAckMessage(
    [property: JsonPropertyName("v")] int Version,
    [property: JsonPropertyName("type")] string Type,
    [property: JsonPropertyName("sessionId")] string SessionId,
    [property: JsonPropertyName("seq")] ulong Sequence,
    [property: JsonPropertyName("buttonId")] string ButtonId,
    [property: JsonPropertyName("status")] string Status,
    [property: JsonPropertyName("reason")] string Reason = ""
);

public sealed class ButtonBoxParseException : Exception
{
    public ButtonBoxParseException(string message) : base(message) { }
}

public static class ButtonBoxProtocol
{
    public const int CurrentVersion = 1;

    public static uint ComputeButtonEventCrc(int version, string type, ulong sessionId, ulong seq, string buttonId, string actionText)
    {
        string canonical = $"{version}|{type}|{sessionId}|{seq}|{buttonId}|{actionText}";
        return Crc32.ComputeUtf8(canonical);
    }

    public static ButtonEventMessage ParseAndVerify(string json)
    {
        using var doc = JsonDocument.Parse(json);
        var root = doc.RootElement;
        if (root.ValueKind != JsonValueKind.Object)
        {
            throw new ButtonBoxParseException("Expected JSON object.");
        }

        if (!root.TryGetProperty("v", out var vProp) || vProp.GetInt32() != CurrentVersion)
        {
            throw new ButtonBoxParseException("Unsupported or missing protocol version.");
        }

        string type = root.TryGetProperty("type", out var tProp) ? (tProp.GetString() ?? "") : "";
        if (type != "btn" && type != "release_all")
        {
            throw new ButtonBoxParseException($"Unknown message type '{type}'.");
        }

        ulong sessionId = ParseSessionId(root);
        if (!root.TryGetProperty("seq", out var seqProp) || !seqProp.TryGetUInt64(out ulong seq) || seq == 0)
        {
            throw new ButtonBoxParseException("Missing or invalid seq.");
        }

        string buttonId = root.TryGetProperty("buttonId", out var bProp) ? (bProp.GetString() ?? "") : "";
        string actionRaw = root.TryGetProperty("action", out var aProp) ? (aProp.GetString() ?? "") : "";

        ButtonAction action = ButtonAction.Tap;
        if (type == "btn")
        {
            if (string.IsNullOrWhiteSpace(buttonId))
            {
                throw new ButtonBoxParseException("Missing buttonId.");
            }
            action = actionRaw switch
            {
                "press" => ButtonAction.Press,
                "release" => ButtonAction.Release,
                "tap" => ButtonAction.Tap,
                "toggle" => ButtonAction.Toggle,
                _ => throw new ButtonBoxParseException($"Unsupported action '{actionRaw}'.")
            };
        }
        else
        {
            buttonId = "";
            actionRaw = "";
        }

        if (!root.TryGetProperty("crc32", out var crcProp) || !crcProp.TryGetUInt32(out uint receivedCrc))
        {
            throw new ButtonBoxParseException("Missing or invalid crc32.");
        }

        uint computed = ComputeButtonEventCrc(CurrentVersion, type, sessionId, seq, buttonId, actionRaw);
        if (receivedCrc != computed)
        {
            throw new ButtonBoxParseException($"CRC32 mismatch: expected {computed}, got {receivedCrc}.");
        }

        long ts = root.TryGetProperty("ts", out var tsProp) && tsProp.TryGetInt64(out long t) ? t : 0;
        return new ButtonEventMessage(CurrentVersion, type, sessionId, seq, buttonId, action, ts, receivedCrc);
    }

    public static string SerializeAck(ulong sessionId, ulong seq, string buttonId, string status, string reason = "")
    {
        var ack = new ButtonAckMessage(CurrentVersion, "btn_ack", sessionId.ToString(), seq, buttonId, status, reason);
        return JsonSerializer.Serialize(ack);
    }

    public static WsControlMessage ParseControlMessage(string json)
    {
        using var doc = JsonDocument.Parse(json);
        var root = doc.RootElement;
        if (root.ValueKind != JsonValueKind.Object)
        {
            throw new ButtonBoxParseException("Expected JSON object.");
        }

        if (!root.TryGetProperty("v", out var vProp) || vProp.GetInt32() != CurrentVersion)
        {
            throw new ButtonBoxParseException("Unsupported or missing protocol version.");
        }

        string type = root.TryGetProperty("type", out var tProp) ? (tProp.GetString() ?? "") : "";
        switch (type)
        {
            case "btn":
            case "release_all":
                return new WsControlMessage(type, ButtonEvent: ParseAndVerify(json));

            case "mouse_move":
            case "mouse_scroll":
            {
                ulong sessionId = TryParseOptionalSessionId(root);
                double dx = root.TryGetProperty("dx", out var dxP) && dxP.TryGetDouble(out double d1) ? d1 : 0.0;
                double dy = root.TryGetProperty("dy", out var dyP) && dyP.TryGetDouble(out double d2) ? d2 : 0.0;
                return new WsControlMessage(type, Trackpad: new TrackpadMessage(CurrentVersion, type, sessionId, dx, dy, "left", "tap"));
            }

            case "mouse_click":
            {
                ulong sessionId = TryParseOptionalSessionId(root);
                string button = root.TryGetProperty("button", out var bP) ? (bP.GetString() ?? "left") : "left";
                string action = root.TryGetProperty("action", out var aP) ? (aP.GetString() ?? "tap") : "tap";
                if (button is not ("left" or "right" or "middle"))
                    throw new ButtonBoxParseException($"Unsupported mouse button '{button}'.");
                if (action is not ("tap" or "press" or "release"))
                    throw new ButtonBoxParseException($"Unsupported mouse action '{action}'.");
                return new WsControlMessage(type, Trackpad: new TrackpadMessage(CurrentVersion, type, sessionId, 0, 0, button, action));
            }

            case "set_transmission":
            {
                string mode = root.TryGetProperty("mode", out var mP) ? (mP.GetString() ?? "simple_auto") : "simple_auto";
                return new WsControlMessage(type, TransmissionMode: mode);
            }

            case "keymap_get":
            case "keymap_reset":
                return new WsControlMessage(type);

            case "keymap_set":
            {
                string actionId = root.TryGetProperty("actionId", out var aP) ? (aP.GetString() ?? "") : "";
                string key = root.TryGetProperty("key", out var kP) ? (kP.GetString() ?? "") : "";
                ushort? scan = root.TryGetProperty("scanCode", out var sP) && sP.TryGetUInt16(out ushort sc) ? sc : null;
                bool? ext = root.TryGetProperty("extended", out var eP) && (eP.ValueKind == JsonValueKind.True || eP.ValueKind == JsonValueKind.False) ? eP.GetBoolean() : null;
                return new WsControlMessage(type, ActionId: actionId, Key: key, ScanCode: scan, Extended: ext);
            }

            default:
                throw new ButtonBoxParseException($"Unknown message type '{type}'.");
        }
    }

    private static ulong TryParseOptionalSessionId(JsonElement root)
    {
        if (!root.TryGetProperty("sessionId", out var sProp)) return 0;
        if (sProp.ValueKind == JsonValueKind.Number && sProp.TryGetUInt64(out ulong num)) return num;
        if (sProp.ValueKind == JsonValueKind.String && ulong.TryParse(sProp.GetString(), out ulong parsed)) return parsed;
        return 0;
    }

    private static ulong ParseSessionId(JsonElement root)
    {
        if (!root.TryGetProperty("sessionId", out var sProp))
        {
            throw new ButtonBoxParseException("Missing sessionId.");
        }
        if (sProp.ValueKind == JsonValueKind.Number && sProp.TryGetUInt64(out ulong num))
        {
            return num;
        }
        if (sProp.ValueKind == JsonValueKind.String && ulong.TryParse(sProp.GetString(), out ulong parsed))
        {
            return parsed;
        }
        throw new ButtonBoxParseException("Invalid sessionId.");
    }
}
