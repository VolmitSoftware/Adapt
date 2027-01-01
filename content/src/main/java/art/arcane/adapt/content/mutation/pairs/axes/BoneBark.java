package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeBarkHide;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
/**
 * Axes leading Trag'Oul, third ability: an axe kill leaves a bone plate over your bark for a few seconds, and the next
 * heavy hit cracks it and loses part of its force. Without a plate, a heavy hit spends a Bark Hide stack the same way.
 */
public final class BoneBark extends PairAbility<BoneBark.Config> {
  private final Map<UUID, Plate> plates = playerState();

  private record Plate(int count, long until) {
  }

  private static final Id BONE_BLOCK = Id.minecraft("bone_block");
  private static final Id BARK = Id.minecraft("oak_wood");
  private static final int SHATTER_TICKS = 16;
  private static final Id BONE_PLACE = Id.minecraft("block.bone_block.place");

  public BoneBark(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone_block"));
    requires(AxeBarkHide.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().absorbByLevel, level), 0), 1);
    statLore(v, Format.duration(getConfig().chargeMillis, 0), 2);
    statLore(v, byLevel(getConfig().maxPlates, level), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef player = e.killer();
    LivingRef victim = e.entity();
    if (player == null || getActiveLevel(player) <= 0 || !ItemKinds.isAxe(player.inventory().mainHand())
        || Mutations.farmed(player, victim)) {
      return;
    }
    long now = System.currentTimeMillis();
    Plate old = plates.get(player.uuid());
    int count = old == null || old.until() <= now ? 1 : old.count() + 1;
    int cap = byLevel(getConfig().maxPlates, getActiveLevel(player));
    plates.put(player.uuid(), new Plate(Math.min(cap, count), now + getConfig().chargeMillis));
    HudStatus.duration(player.uuid(), this, now, getConfig().chargeMillis);
    form(player, victim);
  }

  /** The plate forming: bone plates fly from the corpse to the off-hand shoulder and upper back. */
  private void form(PlayerRef player, LivingRef victim) {
    Vec3 corpse = victim.location().add(0D, victim.height() * 0.5D, 0D).position();
    Vec3 feet = player.location().position();
    Vec3 back = player.location().direction();
    Vec3 behind = new Vec3(-back.x(), 0D, -back.z());
    Vec3 shoulder = (behind.lengthSquared() < 1.0E-6D ? Vec3.ZERO : behind.normalize().multiply(0.3D)).add(0D, 1.3D, 0D);
    Vec3 fromFeet = corpse.subtract(feet);
    ParticleSpec bone = Particles.blockCrack(AdaptApi.platform().host().items().blockState(BONE_BLOCK));
    Fx.cue(this, player, new FxCue(AxesDeclarations.CUE_BONE_PLATE_FORM, FxArgs.builder().vector("from", corpse).build()),
        FxPriority.AMBIENT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .particle(bone, 3, fromFeet.x(), fromFeet.y(), fromFeet.z(), 0.2D, 0.05D)
            .particle(bone, 3, shoulder.x(), shoulder.y(), shoulder.z(), 0.15D, 0.03D)
            .sound(BONE_PLACE, 0.5F, 0.9F));
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || e.damage() < getConfig().heavyHit || getActiveLevel(player) <= 0
        || (!plated(player) && AxesKit.barkStacks(player) <= 0)) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    plates.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    PlayerRef player = use.player();
    if (e == null) {
      return Outcome.MISSED;
    }
    boolean bone = plated(player);
    if (bone) {
      Plate previous = plates.get(player.uuid());
      if (previous.count() == 1) {
        plates.remove(player.uuid());
        HudStatus.clear(player.uuid(), this, HudGlyph.DURATION);
      } else {
        plates.put(player.uuid(), new Plate(previous.count() - 1, previous.until()));
      }
    } else if (AxesKit.spendBark(player, 1) <= 0) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() * (1D - byLevel(getConfig().absorbByLevel, use.level())));
    AxesKit.cue(this, player.location().add(0D, 1D, 0D), AxesDeclarations.CUE_BONE_BARK, FxArgs.EMPTY, FxPriority.COMBAT,
        player, () -> fx(player.location().add(0D, 1D, 0D), FxPriority.COMBAT, FxKind.AESTHETIC, player)
            .burst(Particles.CRIT, 8, 0.4D)
            .sound(Sounds.BLOCK_BONE_BLOCK_BREAK, 0.8F, 0.9F));
    GearRigs.crown(this, player.location(), 0.5D, 1.3D, 0.9D, bone ? BONE_BLOCK : BARK, SHATTER_TICKS, FxKind.AESTHETIC, player,
        GearRigs.EVERYONE);
    return Outcome.INSTANT;
  }

  /** Whether an axe kill's bone plate still covers the player; drops a plate that ran out. */
  private boolean plated(PlayerRef player) {
    Plate until = plates.get(player.uuid());
    if (until == null) {
      return false;
    }
    if (until.until() <= System.currentTimeMillis()) {
      plates.remove(player.uuid());
      return false;
    }
    return true;
  }

  @Override
  public void unregister() {
    plates.clear();
    super.unregister();
  }

  @ConfigDescription("An axe kill leaves a bone plate that cuts the next heavy hit; without one, a heavy hit spends a Bark Hide stack the same way.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of a heavy hit the plate or spent bark takes at levels 1, 2 and 3.", impact = "Higher values blunt heavy hits more.")
    double[] absorbByLevel = {0.35D, 0.45D, 0.55D};
    @ConfigDoc(value = "Damage a hit must reach to count as heavy.", impact = "Lower values crack the plate or spend bark on smaller hits.")
    double heavyHit = 4D;
    @ConfigDoc(value = "How long an axe kill's bone plate lasts, in milliseconds.", impact = "Higher values keep the plate up longer between fights.")
    long chargeMillis = 6_000L;
    @ConfigDoc(value = "Bone plates held at each level.", impact = "Higher values let more kills protect against separate hits.")
    int[] maxPlates = {1, 2, 3};
  }
}
