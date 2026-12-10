package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.decoy.Decoy;
import art.arcane.adapt.api.decoy.DecoyPort;
import art.arcane.adapt.api.decoy.DecoySpec;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.adaptation.stealth.LoseTarget;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Blocking leading Stealth, second ability: a parry leaves a shadow where you stood and slips you a step aside. The
 * attacker loses you and goes for the shadow until it fades.
 */
public final class ParryFade extends ShieldAbility<ParryFade.Config> {
  private final Map<UUID, Fade> fades = playerState();

  public ParryFade(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("gray_dye"), Hook.PARRY);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().stepBlocksByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().decoyTicksByLevel, level) * 50D, 0), 2);
  }

  @Override
  protected void onParry(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (attacker instanceof MobRef) {
      fire(defender, attacker, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    if (!(use.target() instanceof MobRef mob)) {
      return Outcome.MISSED;
    }
    Loc spot = p.location();
    Loc aside = aside(p, byLevel(getConfig().stepBlocksByLevel, use.level()));
    if (aside == null) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().decoyTicksByLevel, use.level());
    fades.put(p.uuid(), new Fade(mob.uuid(), System.currentTimeMillis() + (ticks * 50L)));
    if (!GuardFx.fire(p, BlockingDeclarations.KERNEL_SLIP, use.level())) {
      p.teleport(aside, TeleportCause.PLUGIN);
    }
    if (shadowDouble(p, mob, spot, ticks)) {
      fx(spot.add(0, 1D, 0), FxPriority.COMBAT, FxKind.AESTHETIC, p).sound(Sounds.ENTITY_ILLUSIONER_MIRROR_MOVE, 0.7F, 1.2F);
      return Outcome.lasting(p, ticks);
    }
    AdaptApi.scheduler().runEntity(mob, () -> {
      LoseTarget.dropOwned(mob);
      mob.pathTo(spot, 1D);
    });
    timeline(spot, FxKind.FUNCTIONAL, p)
        .duration(ticks)
        .priority(FxPriority.COMBAT)
        .cullRadius(24D)
        .frame((fx, tick, progress) -> {
          int count = (int) Math.round(3D * Math.min(1D, Math.min(progress * 5D, (1D - progress) * 3D)));
          if (tick % 2 == 0 && count > 0) {
            fx.particle(Particles.SMOKE, count, 0, 0.25D, 0.9D, 0.25D, 0.005D);
          }
        })
        .start();
    fx(spot.add(0, 1D, 0), FxPriority.COMBAT, FxKind.AESTHETIC, p).sound(Sounds.ENTITY_ILLUSIONER_MIRROR_MOVE, 0.7F, 1.2F);
    return Outcome.lasting(p, ticks);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityTargetEvent e) {
    if (!(e.target() instanceof PlayerRef p)) {
      return;
    }
    Fade fade = fades.get(p.uuid());
    if (fade == null || !fade.mob().equals(e.entity().uuid())) {
      return;
    }
    if (System.currentTimeMillis() > fade.until()) {
      fades.remove(p.uuid());
    } else {
      e.setCancelled(true);
    }
  }

  /**
   * Leaves the registered {@code adapt:shadow_double} in the defender's pose where they stood, which the attacker
   * really targets until it fades; false where decoys are not registered content.
   */
  private static boolean shadowDouble(PlayerRef p, MobRef mob, Loc spot, int ticks) {
    DecoyPort decoys = DecoyPort.current();
    if (!decoys.available()) {
      return false;
    }
    Decoy shadow = decoys.spawn(p, spot, DecoySpec.builder(AdaptIds.EntityStyles.SHADOW_DOUBLE)
        .lifetimeTicks(ticks)
        .mimicEquipment()
        .build()).orElse(null);
    if (shadow == null || !(shadow.entity() instanceof LivingRef body)) {
      return false;
    }
    AdaptApi.scheduler().runEntity(mob, () -> mob.setTarget(body));
    return true;
  }

  private static @Nullable Loc aside(PlayerRef p, int blocks) {
    Vec3 look = p.location().direction().withY(0);
    Vec3 forward = look.lengthSquared() < 1.0E-6D ? new Vec3(0, 0, 1) : look.normalize();
    Vec3 side = new Vec3(-forward.z(), 0, forward.x());
    for (int sign : new int[]{1, -1}) {
      for (int step = blocks; step >= 1; step--) {
        Loc at = p.location().add(side.multiply(sign * step));
        if (RiftBlinkPath.isSafeDestination(at, p.height())) {
          return at;
        }
      }
    }
    return null;
  }

  private record Fade(UUID mob, long until) {
  }

  @ConfigDescription("A parry leaves a shadow where you stood and slips you aside; the attacker goes for the shadow.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks you slip aside at levels 1, 2 and 3.", impact = "Higher values put more room between you and the attacker.")
    int[] stepBlocksByLevel = {1, 2, 2};
    @ConfigDoc(value = "Ticks the shadow holds the attacker at levels 1, 2 and 3.", impact = "Higher values keep it busy longer.")
    int[] decoyTicksByLevel = {40, 60, 80};

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 16_000L, 12_000L};
    }
  }
}
