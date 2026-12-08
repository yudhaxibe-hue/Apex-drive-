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
