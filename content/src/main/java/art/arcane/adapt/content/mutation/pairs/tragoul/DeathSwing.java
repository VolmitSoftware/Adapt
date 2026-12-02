package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.fx.ElementLooks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * TragOul leading Axes, third ability: after a Last Rites save, your next axe swing cleaves every enemy around you and
 * heals you for each one it hits.
 */
public final class DeathSwing extends RitesSaveAbility<DeathSwing.Config> {
  private final Map<UUID, Long> armedUntil = playerState();

  public DeathSwing(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_axe"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().windowMillisByLevel, level), 1), 1);
    statLore(v, Format.f(byLevel(getConfig().healCapByLevel, level), 0), 2);
  }

  @Override
  protected void saved(PlayerRef player, RitesSaves.Save save) {
    armedUntil.put(player.uuid(), System.currentTimeMillis() + byLevel(getConfig().windowMillisByLevel,
        getActiveLevel(player)));
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.cause() != DamageCause.ENTITY_ATTACK || !(e.damager() instanceof PlayerRef player)
        || !(e.entity() instanceof LivingRef struck) || AbilityDamage.dealing()) {
      return;
    }
    Long until = armedUntil.get(player.uuid());
    if (until == null || getActiveLevel(player) <= 0 || !axe(player.inventory().mainHand())) {
      return;
    }
    armedUntil.remove(player.uuid());
    if (until >= System.currentTimeMillis()) {
      fire(player, struck, null, false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent hit = context(EntityDamageByEntityEvent.class);
    LivingRef struck = use.target();
    if (hit == null || struck == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double radius = getConfig().radius;
    double damage = hit.damage() * getConfig().damageShare;
    List<LivingRef> caught = new ArrayList<>();
    for (EntityRef entity : player.nearbyEntities(radius, radius, radius)) {
      if (caught.size() >= getConfig().maxTargets) {
        break;
      }
      if (entity instanceof LivingRef living && !living.uuid().equals(struck.uuid()) && !living.isDead()
          && living.has(EntityTrait.ENEMY) && canDamageTarget(player, living)) {
        caught.add(living);
      }
    }
    for (LivingRef living : caught) {
      AdaptApi.scheduler().runEntity(living, () -> {
        if (living.isValid() && !living.isDead()) {
          living.setNoDamageTicks(0);
          AbilityDamage.deal(living, damage, player);
        }
      });
    }
    int healed = (int) Math.min(caught.size() + 1, byLevel(getConfig().healCapByLevel, use.level()));
    player.setHealth(Math.min(player.maxHealth(), player.health() + (healed * getConfig().healPerMob)));
    Loc center = player.location();
    TragoulCues.play(this, center, TragOulDeclarations.CUE_DEATH_SWING, swingArgs(player, radius, caught),
        FxPriority.COMBAT, player, (FxEmitter fx) -> {
          ElementLooks.slashRig(this, center.add(0D, 1D, 0D), Vec3.fromRotation(center.yaw(), 0F), Vec3.UP, radius * 0.8D, 300D, 8,
              new Rgb(192, 48, 58), FxKind.AESTHETIC, player);
          fx.chord(Sounds.ENTITY_SKELETON_HURT, 0.8F, 0.6F, Sounds.BLOCK_BONE_BLOCK_BREAK, 0.8F, 0.8F);
        });

    return Outcome.INSTANT;
  }

  /** A blood arc along the swing, and a drain ribbon back from each mob it caught. */
  static FxArgs swingArgs(PlayerRef player, double radius, List<LivingRef> caught) {
    int count = Math.min(caught.size(), FxArgs.MAX_ENTRIES - 4);
    FxArgs.Builder args = FxArgs.builder()
        .entity("player", player.uuid())
        .number("radius", radius)
        .number("yaw", player.location().yaw())
        .integer("count", count);
    for (int index = 0; index < count; index++) {
      args.entity("t" + index, caught.get(index).uuid());
    }
    return args.build();
  }

  private static boolean axe(ItemRef item) {
    return item != null && !item.isEmpty() && item.type().path().endsWith("_axe");
  }

  @ConfigDescription("After a Last Rites save, your next axe swing cleaves all around you and heals you for each mob it hits.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Time after the save in which the swing counts, in milliseconds, at levels 1, 2 and 3.", impact = "Higher values give you longer to swing.")
    long[] windowMillisByLevel = {3_000L, 4_000L, 5_000L};
    @ConfigDoc(value = "Most mobs the swing heals you for, counting the one you struck, at levels 1, 2 and 3.", impact = "Higher values heal more in a crowd.")
    double[] healCapByLevel = {4D, 5D, 6D};
    @ConfigDoc(value = "Health healed for each mob the swing hits.", impact = "Higher values heal more per mob.")
    double healPerMob = 1D;
    @ConfigDoc(value = "Blocks around you the full circle reaches.", impact = "Higher values catch more of the crowd.")
    double radius = 3.5D;
    @ConfigDoc(value = "Share of the swing's damage each other mob in the circle takes.", impact = "Higher values make the circle hit harder.")
    double damageShare = 0.6D;
    @ConfigDoc(value = "Most other mobs the circle hits.", impact = "Lower values cap work in large crowds.")
    int maxTargets = 8;
  }
}
