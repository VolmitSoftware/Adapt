package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.adaptation.taming.TamingBattleBond;
import art.arcane.adapt.content.adaptation.taming.TamingPreferences;
import art.arcane.adapt.content.adaptation.taming.upgraded.Alpha;
import art.arcane.adapt.content.mutation.pairs.CombatTag;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Taming leading Axes, second ability: an axe hit on a creature your pets are biting heals those pets from the swing's
 * damage and keeps its shred from fading, and a Sundering Cleave arc that lands refreshes Battle Bond on the pack.
 */
public final class BloodiedAxe extends PairAbility<BloodiedAxe.Config> {
  private static final Id AXE_SCRAPE = Id.minecraft("item.axe.scrape");
  private Subscription cleaves = Subscription.NONE;

  public BloodiedAxe(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_axe"));
    requires(SunderingCleave.ID, Alpha.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().healShareByLevel, level), 0), 1);
    statLore(v, Format.duration(getConfig().biteWindowMillis, 0), 2);
    statLore(v, Format.f(getConfig().bondRadius, 0), 3);
  }

  @Override
  protected void onRuntimeActivated() {
    cleaves = SunderingCleave.onCleave(this::swung);
  }

  @Override
  public void unregister() {
    cleaves.cancel();
    super.unregister();
  }

  void swung(PlayerRef player, SunderingCleave.Cleave cleave) {
    if (cleave.hit().isCancelled() || getActiveLevel(player) <= 0 || !requirementsMet(player)) {
      return;
    }
    if (!cleave.arcTargets().isEmpty()) {
      bond(player);
    }
    List<LivingRef> biters = new ArrayList<>();
    for (LivingRef pet : CombatTag.biters(player, cleave.primary(), getConfig().biteWindowMillis)) {
      if (TamePets.isOwnedPet(pet, player.uuid())) {
        biters.add(pet);
      }
    }
    if (!biters.isEmpty()) {
      fire(player, cleave.primary(), cleave.primary().location(), false, new Feed(cleave.hit().damage(), biters));
    }
  }

  /** Battle Bond's buffs on every pet within reach, as the bond itself gives them. */
  private void bond(PlayerRef player) {
    TamingBattleBond battleBond = owned(TamingBattleBond.ID, TamingBattleBond.class);
    boolean speed = battleBond == null || battleBond.preferenceEnabled(player, TamingPreferences.SPEED);
    boolean visuals = battleBond == null || battleBond.preferenceEnabled(player, TamingPreferences.VISUALS);
    int ticks = getConfig().bondTicks;
    int amplifier = getConfig().bondAmplifier;
    for (LivingRef pet : TamePets.near(player, getConfig().bondRadius)) {
      AdaptApi.scheduler().runEntity(pet, () -> TamingBattleBond.applyBuffs(pet, amplifier, ticks, speed, visuals));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Feed feed = context(Feed.class);
    PlayerRef player = use.player();
    if (feed == null || !(use.target() instanceof LivingRef target) || feed.damage() <= 0D) {
      return Outcome.MISSED;
    }
    double each = feed.damage() * byLevel(getConfig().healShareByLevel, use.level()) / feed.pets().size();
    Vec3 from = target.location().add(0D, target.height() * 0.5D, 0D).position();
    boolean first = true;
    for (LivingRef pet : feed.pets()) {
      boolean sound = first;
      first = false;
      AdaptApi.scheduler().runEntity(pet, () -> mend(player, pet, each, from, sound));
    }
    SunderingCleave cleave = owned(SunderingCleave.ID, SunderingCleave.class);
    if (cleave != null) {
      cleave.refresh(player, target);
    }
    addStat(player, "taming.bloodied-axe.pets-fed", feed.pets().size());
    return Outcome.QUIET;
  }

  /** Heals {@code pet} by {@code amount}, never past its missing health, and draws the blood pulled into it. */
  private void mend(PlayerRef player, LivingRef pet, double amount, Vec3 from, boolean sound) {
    if (!pet.isValid() || pet.isDead()) {
      return;
    }
    double healed = Math.min(amount, Math.max(0D, pet.maxHealth() - pet.health()));
    if (healed > 0D) {
      pet.heal(healed);
    }
    Vec3 chest = pet.location().add(0D, pet.height() * 0.6D, 0D).position();
    cue(pet.location(), new FxCue(TamingDeclarations.CUE_BLOODIED_AXE, FxArgs.builder().vector("from", from)
            .number("height", pet.height()).flag("sound", sound).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> {
          fallback.line(Particles.DAMAGE_INDICATOR, from.x(), from.y(), from.z(), 5)
              .particle(Particles.HEART, 1, 0D, chest.y() - pet.location().y(), 0D, 0.1D, 0D);
          if (sound) {
            fallback.chord(AXE_SCRAPE, 0.4F, 1.2F, Sounds.ENTITY_WOLF_PANT, 0.5F, 1F);
          }
        });
  }

  private record Feed(double damage, List<LivingRef> pets) {
  }

  @ConfigDescription("Axe hits on a creature your pets are biting heal those pets and keep its shred; your cleave arcs refresh the pack's Battle Bond.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the swing's damage healed into the pets biting the target, split between them, at levels 1, 2 and 3.", impact = "Higher values keep the pack alive longer.")
    double[] healShareByLevel = {0.25D, 0.35D, 0.45D};
    @ConfigDoc(value = "How recently a pet must have bitten the target to be healed, in milliseconds.", impact = "Higher values heal pets that bit a while ago.")
    long biteWindowMillis = 4_000L;
    @ConfigDoc(value = "How far from you pets get Battle Bond when your cleave arc lands, in blocks.", impact = "Higher values bond more of a spread-out pack.")
    double bondRadius = 8D;
    @ConfigDoc(value = "Ticks of Battle Bond a cleave arc gives each pet.", impact = "Higher values keep the bond up between swings.")
    int bondTicks = 60;
    @ConfigDoc(value = "Battle Bond tier a cleave arc gives, 0 for the first.", impact = "Higher values give stronger speed, regeneration and strength.")
    int bondAmplifier = 0;
  }
}
