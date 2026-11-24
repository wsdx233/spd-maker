package dev.spdmaker.api.hero;

/** Injects a talent, or places it in an existing vanilla talent's slot, for one vanilla class. */
public final class TalentEdit {
    public final String heroId, replacedId, talentId;
    /** 1–4 for an injection; 0 for a replacement (the native slot decides its tier). */
    public final int tier;

    public TalentEdit(String heroId, int tier, String replacedId, String talentId) {
        this.heroId = HeroSpec.qualified(heroId);
        this.talentId = HeroSpec.qualified(talentId);
        if (!heroId.startsWith("vanilla:") || talentId.startsWith("vanilla:")) {
            throw new IllegalArgumentException("Talent edits require a vanilla hero and a registered talent");
        }
        try { HeroSpec.Base.valueOf(heroId.substring(8).toUpperCase(java.util.Locale.ROOT)); }
        catch (IllegalArgumentException e) { throw new IllegalArgumentException("Unknown vanilla hero: " + heroId, e); }
        if (replacedId != null && !HeroSpec.qualified(replacedId).startsWith("vanilla:")) {
            throw new IllegalArgumentException("Replacement target must be a vanilla talent");
        }
        this.replacedId = replacedId;
        this.tier = replacedId == null ? HeroSpec.integer(tier, 1, 4, "tier") : 0;
    }
}
