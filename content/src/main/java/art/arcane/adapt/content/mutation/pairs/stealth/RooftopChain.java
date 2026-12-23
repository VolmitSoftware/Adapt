package art.arcane.adapt.content.mutation.pairs.stealth;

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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Stealth leading Agility, second ability: a kill from the shadows refills Skyrunner's mid-air charges in the air or
 * banks extra ones for the next takeoff on the ground, snaps Slipstream to full speed with a fresh slide, and from
 * level 2 adds a short Speed effect.
 */
public final class RooftopChain extends PairAbility<RooftopChain.Config> {
  private static final Id SPEED = Id.minecraft("speed");

  public RooftopChain(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sugar"));
    requires(Skyrunner.ID, Slipstream.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().bankByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().speedTicksByLevel, level) * 50L, 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    LivingRef victim = e.entity();
    PlayerRef killer = victim instanceof PlayerRef ? null : StealthCore.unseenKiller(victim);
    if (killer == null || getActiveLevel(killer) <= 0) {
      return;
    }
    fire(killer, victim, victim.location(), Mutations.farmed(killer, victim), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int level = use.level();
    Config config = getConfig();
    Skyrunner sky = PairAbility.owned(Skyrunner.ID, Skyrunner.class);
    Slipstream stream = PairAbility.owned(Slipstream.ID, Slipstream.class);
    boolean air = !player.isOnGround();
    if (sky != null && sky.getActiveLevel(player) > 0) {
      if (air) {
        int full = sky.getMidAirCharges(sky.getActiveLevel(player));
        sky.setCharges(player, full, full);
      } else {
        sky.bonusCharges(player, byLevel(config.bankByLevel, level), System.currentTimeMillis() + config.bankMillis);
      }
    }
    if (stream != null && stream.getActiveLevel(player) > 0) {
      stream.fill(player.uuid(), config.rampHoldMillis);
      stream.resetSlide(player.uuid());
    }
    int ticks = byLevel(config.speedTicksByLevel, level);
    int amplifier = byLevel(config.speedAmpByLevel, level);
    if (amplifier >= 0 && ticks > 0) {
      player.addEffect(EffectInstance.of(SPEED, ticks, amplifier));
    }
    EntityDeathEvent death = context(EntityDeathEvent.class);
    Vec3 back = player.location().direction().multiply(-1D);
    cue(player.location(), new FxCue(StealthDeclarations.cue("rooftop_chain"), FxArgs.builder()
            .vector("dir", back).vector("body", death == null ? player.location().position()
                : death.entity().location().position()).build()), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.burst(Particles.SMOKE, 3, 0.15D).sound(Sounds.ITEM_ARMOR_EQUIP_LEATHER, 0.4F, 1.6F));
    addStat(player, "stealth.rooftop-chain.chains", 1);
    return Outcome.QUIET;
  }

  @ConfigDescription("A kill from the shadows refills or banks Skyrunner charges and puts Slipstream at full speed with a fresh slide.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra mid-air charges banked by a kill on the ground at levels 1, 2 and 3.", impact = "Higher values give more air on the next takeoff.")
    int[] bankByLevel = {1, 1, 2};
    @ConfigDoc(value = "How long a banked charge waits for the next takeoff, in milliseconds.", impact = "Higher values give more time to take off.")
    long bankMillis = 8_000L;
    @ConfigDoc(value = "Speed effect level at levels 1, 2 and 3, from 0 for Speed I; -1 for none.", impact = "Higher values run faster after a kill.")
    int[] speedAmpByLevel = {-1, 0, 1};
    @ConfigDoc(value = "How long the Speed effect lasts at levels 1, 2 and 3, in ticks.", impact = "Higher values keep the speed longer.")
    int[] speedTicksByLevel = {0, 60, 80};
    @ConfigDoc(value = "How long Slipstream holds its top speed after a kill while you run, in milliseconds.", impact = "Higher values keep the run at its ceiling longer.")
    long rampHoldMillis = 2_000L;
  }
}
