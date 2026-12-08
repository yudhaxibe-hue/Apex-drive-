using System.Text.RegularExpressions;

namespace ApexDrive.Core.Keymap;

public sealed record ControlsSiiMismatch(
    string ActionId,
    string MixName,
    string ExpectedKey,
    string ActualExpression,
    string Status // "matched" | "mismatch" | "unbound" | "missing_mix"
);

public sealed record ControlsSiiReport(
    int MatchedCount,
    int MismatchCount,
    int UnboundCount,
    int MissingMixCount,
    IReadOnlyList<ControlsSiiMismatch> Items
);

/// <summary>
/// Parses ETS2 profile controls.sii (`config_lines[n]: "mix <name> `<expr>`"`) and diffs against ets2-keymap.json.
/// </summary>
public static partial class ControlsSiiVerifier
{
    [GeneratedRegex(@"config_lines\[\d+\]:\s*""mix\s+([a-zA-Z0-9_]+)\s+`([^`]*)`""", RegexOptions.Compiled)]
    private static partial Regex MixLineRegex();

    private static readonly Dictionary<string, string[]> KeyToSiiTokens = new(StringComparer.OrdinalIgnoreCase)
    {
        ["E"] = ["keyboard.e"],
        ["Space"] = ["keyboard.space"],
        ["B"] = ["keyboard.b"],
        ["NumpadPlus"] = ["keyboard.numplus", "keyboard.num_plus"],
        ["NumpadMinus"] = ["keyboard.numminus", "keyboard.num_minus"],
        [";"] = ["keyboard.semicolon"],
        ["'"] = ["keyboard.apostrophe"],
        ["V"] = ["keyboard.v"],
        ["U"] = ["keyboard.u"],
        ["Y"] = ["keyboard.y"],
        ["LShift"] = ["keyboard.lshift"],
        ["LCtrl"] = ["keyboard.lcontrol", "keyboard.lctrl"],
        ["L"] = ["keyboard.l"],
        ["K"] = ["keyboard.k"],
        ["F"] = ["keyboard.f"],
        ["O"] = ["keyboard.o"],
        ["J"] = ["keyboard.j"],
        ["N"] = ["keyboard.n"],
        ["H"] = ["keyboard.h"],
        ["P"] = ["keyboard.p"],
        ["["] = ["keyboard.lbracket"],
        ["]"] = ["keyboard.rbracket"],
        ["C"] = ["keyboard.c"],
        ["PageUp"] = ["keyboard.pgup", "keyboard.prior"],
        ["PageDown"] = ["keyboard.pgdn", "keyboard.next"],
        ["Home"] = ["keyboard.home"],
        ["End"] = ["keyboard.end"],
        ["T"] = ["keyboard.t"],
        ["Insert"] = ["keyboard.insert"],
        ["Delete"] = ["keyboard.delete"],
        ["Numpad7"] = ["keyboard.num7"],
        ["Numpad1"] = ["keyboard.num1"],
        ["Numpad8"] = ["keyboard.num8"],
        ["Numpad2"] = ["keyboard.num2"],
        ["Numpad9"] = ["keyboard.num9"],
        ["Numpad3"] = ["keyboard.num3"],
        ["Numpad0"] = ["keyboard.num0"],
        ["NumpadDot"] = ["keyboard.numperiod", "keyboard.numdecimal"],
        ["I"] = ["keyboard.i"],
        ["Enter"] = ["keyboard.enter", "keyboard.return"],
        ["F2"] = ["keyboard.f2"],
        ["F3"] = ["keyboard.f3"],
        ["F4"] = ["keyboard.f4"],
        ["F5"] = ["keyboard.f5"],
        ["F6"] = ["keyboard.f6"],
        ["F7"] = ["keyboard.f7"],
        ["F8"] = ["keyboard.f8"],
        ["M"] = ["keyboard.m"],
        ["G"] = ["keyboard.g"],
        ["R"] = ["keyboard.r"],
        ["1"] = ["keyboard.key1", "keyboard.1"],
        ["2"] = ["keyboard.key2", "keyboard.2"],
        ["3"] = ["keyboard.key3", "keyboard.3"],
        ["7"] = ["keyboard.key7", "keyboard.7"],
        ["8"] = ["keyboard.key8", "keyboard.8"],
        ["Numpad4"] = ["keyboard.num4"],
        ["Numpad6"] = ["keyboard.num6"]
    };

    public static Dictionary<string, string> ParseMixLines(string controlsSiiContent)
    {
        var result = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);
        foreach (Match match in MixLineRegex().Matches(controlsSiiContent))
        {
            string mixName = match.Groups[1].Value.Trim();
            string expr = match.Groups[2].Value.Trim();
            result[mixName] = expr;
        }
        return result;
    }

    public static ControlsSiiReport Verify(string controlsSiiContent, Ets2Keymap keymap)
    {
        var mixMap = ParseMixLines(controlsSiiContent);
        var items = new List<ControlsSiiMismatch>();
        int matched = 0, mismatched = 0, unbound = 0, missing = 0;

        foreach (var (actionId, entry) in keymap.Actions)
        {
            if (!mixMap.TryGetValue(entry.ControlsSiiMix, out string? actualExpr))
            {
                missing++;
                items.Add(new ControlsSiiMismatch(actionId, entry.ControlsSiiMix, entry.Key, "", "missing_mix"));
                continue;
            }

            if (string.IsNullOrWhiteSpace(actualExpr) || !actualExpr.Contains("keyboard.", StringComparison.OrdinalIgnoreCase))
            {
                unbound++;
                items.Add(new ControlsSiiMismatch(actionId, entry.ControlsSiiMix, entry.Key, actualExpr, "unbound"));
                continue;
            }

            if (KeyToSiiTokens.TryGetValue(entry.Key, out var expectedTokens) &&
                expectedTokens.Any(tok => actualExpr.Contains(tok, StringComparison.OrdinalIgnoreCase)))
            {
                matched++;
                items.Add(new ControlsSiiMismatch(actionId, entry.ControlsSiiMix, entry.Key, actualExpr, "matched"));
            }
            else
            {
                mismatched++;
                items.Add(new ControlsSiiMismatch(actionId, entry.ControlsSiiMix, entry.Key, actualExpr, "mismatch"));
            }
        }

        return new ControlsSiiReport(matched, mismatched, unbound, missing, items);
    }
}
