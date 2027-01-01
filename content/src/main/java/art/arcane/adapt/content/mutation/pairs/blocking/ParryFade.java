package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.adaptation.stealth.LoseTarget;
import art.arcane.adapt.content.adaptation.stealth.StealthShadowDecoy;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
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

import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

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
    statLore(v, Format.pc(byLevel(getConfig().ambushShare, level), 0), 3);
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
    StealthShadowDecoy shadows = PairAbility.owned(StealthShadowDecoy.ID, StealthShadowDecoy.class);
    UUID attacker = mob.uuid();
    EntityRef body = shadows == null ? null : shadows.spawnDouble(this, p, spot, ticks, 8D,
        candidate -> candidate.uuid().equals(attacker), 1);
    if (body == null) {
      AdaptApi.scheduler().runEntity(mob, () -> {
        LoseTarget.dropOwned(mob);
        mob.pathTo(spot, 1D);
      });
    }
    fx(spot.add(0, 1D, 0), FxPriority.COMBAT, FxKind.AESTHETIC, p)
        .sound(Sounds.ITEM_ARMOR_EQUIP_LEATHER, 0.24F, 0.86F);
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

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void ambush(EntityDamageByEntityEvent event) {
    if (!(event.damager() instanceof PlayerRef player) || !(event.entity() instanceof MobRef target)
        || AbilityDamage.dealing() || AbilityDamage.fixed(event) || event.damage() <= 0D) {
      return;
    }
    Fade fade = fades.get(player.uuid());
    if (fade == null || !fade.mob().equals(target.uuid()) || fade.until() < System.currentTimeMillis()
        || getActiveDamageLevel(player, target) <= 0 || Mutations.farmed(player, target)
        || TargetRules.claimed(target) || TargetRules.isBoss(target) || !TargetRules.harmable(this, player, target)
        || !fades.remove(player.uuid(), fade)) {
      return;
    }
    event.setDamage(event.damage() * (1D + byLevel(getConfig().ambushShare, getActiveLevel(player))));
    Vec3 away = target.location().position().subtract(player.location().position()).withY(0D);
    if (away.lengthSquared() > 1.0E-6D) {
      target.setVelocity(away.normalize().multiply(0.8D).withY(0.25D));
    }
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
    @ConfigDoc(value = "Bonus on your first hit against a distracted attacker.", impact = "Higher values reward a faster follow-up.")
    double[] ambushShare = {0.5D, 0.75D, 1D};
  }
}
