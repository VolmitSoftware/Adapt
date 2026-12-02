package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.tragoul.TragoulNova;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Blocking leading Trag'oul, third ability: a parry finishes a weakened mob and its corpse bursts in a blood nova. */
public final class FinalParry extends ShieldAbility<FinalParry.Config> {
  private final TragoulNova nova = new TragoulNova(this, new TragoulNova.Settings() {
    @Override
    public boolean ignorePassiveMobs() {
      return false;
    }

    @Override
    public long chainSuppressionMillis() {
      return 5_000L;
    }

    @Override
    public int maxTargets() {
      return getConfig().novaMaxTargets;
    }

    @Override
    public double radius(int level) {
      return getConfig().novaRadius;
    }

    @Override
    public double damage(int level, double victimMaxHealth) {
      return Math.min(getConfig().novaMaxDamage, getConfig().novaBaseDamage + (victimMaxHealth * getConfig().novaHealthShare));
    }
  }, (PlayerRef owner, List<LivingRef> hits) -> {
  });

  public FinalParry(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("nether_wart"), Hook.PARRY);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().healthShareByLevel, level), 0), 1);
  }

  @Override
  protected void onParry(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (attacker == null || attacker instanceof PlayerRef || attacker.has(EntityTrait.BOSS) || attacker.maxHealth() <= 0D) {
      return;
    }
    int level = getActiveLevel(defender);
    if (attacker.health() <= attacker.maxHealth() * byLevel(getConfig().healthShareByLevel, level)) {
      fire(defender, attacker, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef attacker = use.target();
    PlayerRef defender = use.player();
    if (attacker == null || !attacker.isValid() || attacker.isDead() || !canDamageTarget(defender, attacker)) {
      return Outcome.MISSED;
    }
    double lethal = attacker.health() + attacker.absorption() + getConfig().overkill;
    AdaptApi.scheduler().runEntity(attacker, () -> {
      if (attacker.isValid() && !attacker.isDead()) {
        attacker.setNoDamageTicks(0);
        AbilityDamage.deal(attacker, lethal, defender);
        nova.request(defender, attacker, false);
      }
    });
    GuardFx.accent(this, defender, BlockingDeclarations.CUE_PARRY, GuardFx.args("hitstop", 4), defender);
    GuardFx.shock(attacker.location(), 2.5D, 0.7D, defender);
    GuardFx.cue(this, attacker.location().add(0, attacker.height() * 0.6D, 0), BlockingDeclarations.CUE_NOVA, FxArgs.EMPTY,
        FxPriority.COMBAT, defender, (FxEmitter emitter) -> emitter
            .burst(Particles.CRIT, 12, 0.4D)
            .sound(Sounds.ENTITY_SKELETON_HURT, 0.8F, 0.6F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A parry kills a mob at low health and bursts its corpse; bosses and players are never killed this way.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of its health at or below which a parried mob dies, at levels 1, 2 and 3.", impact = "Higher values finish mobs sooner.")
    double[] healthShareByLevel = {0.2D, 0.25D, 0.3D};
    @ConfigDoc(value = "Damage dealt beyond the mob's health and absorption, to get past its armor.", impact = "Higher values make the kill surer against armored mobs.")
    double overkill = 1000D;
    @ConfigDoc(value = "Blocks around the finished mob the blood nova reaches.", impact = "Higher values hit more of the crowd.")
    double novaRadius = 4D;
    @ConfigDoc(value = "Flat blood nova damage to each enemy it reaches.", impact = "Higher values make the nova hit harder.")
    double novaBaseDamage = 3D;
    @ConfigDoc(value = "Share of the finished mob's most health added to the nova damage.", impact = "Higher values make big kills burst harder.")
    double novaHealthShare = 0.2D;
    @ConfigDoc(value = "Most blood nova damage to one enemy.", impact = "Caps the burst against very large mobs.")
    double novaMaxDamage = 16D;
    @ConfigDoc(value = "Most enemies one blood nova damages.", impact = "Lower values cap work in large crowds.")
    int novaMaxTargets = 8;

    public Config() {
      cooldownMillisByLevel = new long[]{30_000L, 25_000L, 20_000L};
    }
  }
}
