package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.brewing.upgraded.WitchsShelf;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Hunter leading Brewing, third ability: when Blood Frenzy fires from a hit by a living attacker, the harmful effects
 * with the most time left leave you and land on whoever hit you.
 */
public final class BitterBlood extends PairAbility<BitterBlood.Config> {
  private Subscription frenzyHook = Subscription.NONE;

  public BitterBlood(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("poisonous_potato"));
    requires(BloodFrenzy.ID, WitchsShelf.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().effectsByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().amplifierBonusByLevel, level), 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  @Override
  protected void onRuntimeActivated() {
    frenzyHook = BloodFrenzy.onFrenzy(this::frenzied);
  }

  @Override
  public void unregister() {
    frenzyHook.cancel();
    super.unregister();
  }

  void frenzied(BloodFrenzy.Grant grant) {
    PlayerRef player = grant.player();
    LivingRef attacker = grant.attacker();
    if (grant.cause() == BloodFrenzy.Cause.STRUCK && attacker != null && getActiveLevel(player) > 0) {
      fire(player, attacker, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!(use.target() instanceof LivingRef attacker) || attacker.uuid().equals(player.uuid()) || attacker.isDead()
        || !attacker.isValid() || !canDamageTarget(player, attacker)) {
      return Outcome.MISSED;
    }
    List<EffectInstance> carried = new ArrayList<>();
    for (String name : getConfig().effects) {
      EffectInstance effect = player.effect(Id.parse(name));
      if (effect != null) {
        carried.add(effect);
      }
    }
    carried.sort(Comparator.comparingLong((EffectInstance effect) -> effect.isInfinite() ? Long.MAX_VALUE
        : effect.durationTicks()).reversed());
    int moved = 0;
    int count = (int) byLevel(getConfig().effectsByLevel, use.level());
    int bonus = (int) byLevel(getConfig().amplifierBonusByLevel, use.level());
    for (EffectInstance effect : carried.subList(0, Math.min(count, carried.size()))) {
      int ticks = effect.isInfinite() ? getConfig().playerCapTicks : effect.durationTicks();
      if (attacker instanceof PlayerRef) {
        ticks = Math.min(ticks, getConfig().playerCapTicks);
      }
      player.removeEffect(effect.type());
      if (attacker.addEffect(EffectInstance.of(effect.type(), Math.max(1, ticks), effect.amplifier() + bonus)
          .withAmbient(effect.ambient()).withParticles(effect.particles()).withIcon(effect.icon()))) {
        moved++;
      }
    }
    if (moved <= 0) {
      return Outcome.MISSED;
    }
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    Loc from = FxAnchors.contact(player, attacker.location());
    Loc to = FxAnchors.contact(attacker, player.location());
    cue(from, new FxCue(HunterPairCues.BITTER_BLOOD, FxArgs.builder().vector("to", to.position())
            .number("count", moved).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
            .line(Particles.dust(SkillMaterial.HUNTER_BLOOD, 0.7F), to.x(), to.y(), to.z(), 10)
            .sound(Sounds.ENTITY_WITCH_THROW, 0.4F, 0.7F));
    addStat(player, "hunter.bitter-blood.effects-returned", moved);
    return Outcome.QUIET;
  }

  @ConfigDescription("When Blood Frenzy fires from a hit by a living attacker, your harmful effects with the most time left move to them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How many harmful effects move at levels 1, 2 and 3.", impact = "Higher values return more of your afflictions per frenzy.")
    int[] effectsByLevel = {1, 1, 2};
    @ConfigDoc(value = "Levels added to each returned effect at levels 1, 2 and 3.", impact = "Higher values return effects stronger than they arrived.")
    int[] amplifierBonusByLevel = {0, 0, 1};
    @ConfigDoc(value = "Longest an effect passed to a player can last, in ticks.", impact = "Higher values let returned effects stay on players longer.")
    int playerCapTicks = 200;
    @ConfigDoc(value = "Effects that can move, never Blood Frenzy's own Hunger.", impact = "Adding an effect lets it be returned.")
    String[] effects = {"minecraft:poison", "minecraft:wither", "minecraft:slowness", "minecraft:weakness",
        "minecraft:mining_fatigue", "minecraft:blindness", "minecraft:darkness", "minecraft:nausea",
        "minecraft:levitation"};

    public Config() {
      cooldownMillisByLevel = new long[]{6_000L, 5_000L, 4_000L};
    }
  }
}
