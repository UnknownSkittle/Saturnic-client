package namidevelopment.kiriyaga.nami.impl.feature.miscellaneous;

import namidevelopment.kiriyaga.api.annotation.RegisterFeature;
import namidevelopment.kiriyaga.api.annotation.SubscribeEvent;
import namidevelopment.kiriyaga.api.event.EventPriority;
import namidevelopment.kiriyaga.api.event.impl.ChatMessageEvent;
import namidevelopment.kiriyaga.api.model.feature.Feature;
import namidevelopment.kiriyaga.api.model.feature.FeatureCategory;
import namidevelopment.kiriyaga.api.model.setting.BoolSetting;
import namidevelopment.kiriyaga.api.model.setting.IntSetting;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import static namidevelopment.kiriyaga.api.NamiApi.*;

@RegisterFeature
public class ChatTuringTestFeature extends Feature {

    public final BoolSetting hideFlagged = addSetting(new BoolSetting("HideFlagged", false));
    public final BoolSetting flagRepeated = addSetting(new BoolSetting("FlagRepeated", true));
    public final BoolSetting flagSpamPatterns = addSetting(new BoolSetting("FlagSpamPatterns", true));
    public final IntSetting repeatWindowSeconds = addSetting(new IntSetting("RepeatWindow", 30, 5, 300));
    public final IntSetting repeatThreshold = addSetting(new IntSetting("RepeatThreshold", 3, 2, 10));
    public final BoolSetting notify = addSetting(new BoolSetting("Notify", true));

    private static final class Msg {
        final String text;
        final long time;
        Msg(String text, long time) { this.text = text; this.time = time; }
    }

    private final Deque<Msg> recent = new ArrayDeque<>();
    private final Map<String, Integer> counts = new HashMap<>();

    public ChatTuringTestFeature() {
        super("ChatTuringTest", "Heuristically flags likely bot chat messages and can hide them.", FeatureCategory.of("Miscellaneous"), "turingtest", "antibotchat");
        repeatThreshold.setShowCondition(flagRepeated::get);
        repeatWindowSeconds.setShowCondition(flagRepeated::get);
    }

    @Override
    protected void onDisable() {
        recent.clear();
        counts.clear();
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onChat(ChatMessageEvent event) {
        if (event == null || event.isCancelled()) return;
        String raw = event.getMessage();
        if (raw == null) return;
        String msg = normalize(raw);
        if (msg.isEmpty()) return;

        // Don't flag our own client messages
        if (msg.startsWith("[saturnic]") || msg.startsWith("[nami]")) return;

        boolean flagged = false;
        String reason = "";

        if (flagRepeated.get()) {
            pruneOld();
            int c = counts.getOrDefault(msg, 0) + 1;
            counts.put(msg, c);
            recent.addLast(new Msg(msg, System.currentTimeMillis()));
            if (c >= repeatThreshold.get()) {
                flagged = true;
                reason = "repeated x" + c;
            }
        }

        if (!flagged && flagSpamPatterns.get()) {
            String spamReason = spamReason(msg);
            if (spamReason != null) {
                flagged = true;
                reason = spamReason;
            }
        }

        if (!flagged) return;

        if (notify.get()) {
            CHAT_SERVICE.sendRaw("§8[§dTuring§8] §7Flagged bot-like chat (" + reason + "): §f" + trim(raw, 80));
        }
        if (hideFlagged.get()) {
            event.setCancelled(true);
        }
    }

    private String spamReason(String msg) {
        String lower = msg.toLowerCase(Locale.ROOT);
        // Common bot/spam heuristics (simple, not perfect)
        if (lower.contains("discord.gg/") || lower.contains("t.me/") || lower.contains("join my")) return "invite/link spam";
        if (lower.contains("free kits") || lower.contains("best kit") || lower.contains("tp to me")) return "spam phrase";
        if (lower.matches(".*(.)\\1{7,}.*")) return "character spam";
        if (lower.length() < 4 && !lower.matches("[a-z]{1,3}")) return "low-signal";
        // excessive caps
        int letters = 0, caps = 0;
        for (int i = 0; i < msg.length(); i++) {
            char c = msg.charAt(i);
            if (Character.isLetter(c)) { letters++; if (Character.isUpperCase(c)) caps++; }
        }
        if (letters >= 12 && caps >= letters * 0.85) return "all-caps spam";
        return null;
    }

    private void pruneOld() {
        long cutoff = System.currentTimeMillis() - (repeatWindowSeconds.get() * 1000L);
        while (!recent.isEmpty() && recent.peekFirst().time < cutoff) {
            Msg old = recent.removeFirst();
            int c = counts.getOrDefault(old.text, 0) - 1;
            if (c <= 0) counts.remove(old.text); else counts.put(old.text, c);
        }
    }

    private static String normalize(String s) {
        return s.replaceAll("§.", "").trim().toLowerCase(Locale.ROOT);
    }

    private static String trim(String s, int n) {
        if (s == null) return "";
        String clean = s.replaceAll("§.", "");
        return clean.length() <= n ? clean : clean.substring(0, n) + "...";
    }
}
