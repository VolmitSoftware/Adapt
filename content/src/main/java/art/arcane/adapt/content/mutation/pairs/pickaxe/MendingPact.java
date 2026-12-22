package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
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
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.Experience;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Pickaxes leading Enchanting, second ability: a Mending pickaxe worn below a quarter of its durability pulls nearby
 * experience orbs in; with none near, it mends from the progress toward the player's next level, never a whole level.
 */
public final class MendingPact extends PairAbility<MendingPact.Config> {
  static final int STREAKS = 3;
  private static final Id MENDING = Id.minecraft("mending");
  private static final int DURABILITY_PER_POINT = 2;

  public MendingPact(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("experience_bottle"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().pullRadiusByLevel, level), 1);
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(PlayerItemDamageEvent e) {
    PlayerRef player = e.player();
    ItemRef item = e.item();
    if (getActiveLevel(player) <= 0 || !ItemKinds.isPickaxe(item) || !item.isSimilar(player.inventory().mainHand())
        || item.enchantmentLevel(MENDING) <= 0
        || item.maxDamage() - (item.damage() + e.damage()) > item.maxDamage() * getConfig().lowShare) {
      return;
    }
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    double radius = byLevel(getConfig().pullRadiusByLevel, use.level());
    Loc to = player.location().add(0, 0.5D, 0);
    int pulled = 0;
    for (EntityRef entity : player.nearbyEntities(radius, radius, radius)) {
      if (pulled >= getConfig().maxOrbs) {
        break;
      }
      if (entity.has(EntityTrait.EXPERIENCE_ORB) && entity.isValid()) {
        if (pulled < STREAKS) {
          cue(entity.location(),
              new FxCue(PickaxesDeclarations.CUE_ORB_STREAK, FxArgs.builder().entity("target", player.uuid()).build()),
              FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter fallback) -> {
              });
        }
        entity.teleport(to, TeleportCause.PLUGIN);
        pulled++;
      }
    }
    if (pulled == 0 && !drawBar(player, use.level())) {
      return Outcome.MISSED;
    }
    Vec3 hand = FxAnchors.handOffset(player, Hand.MAIN_HAND);
    cue(player, new FxCue(PickaxesDeclarations.CUE_ORB_GATHER, FxArgs.builder().flag("bar", pulled == 0).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .particle(Particles.dust(SkillMaterial.ENCHANTING_EXPERIENCE, 0.5F), 3, hand.x(), hand.y(), hand.z(), 0.1D, 0D)
            .particle(Particles.dust(SkillMaterial.PICKAXE_STONE, 0.5F), 2, hand.x(), hand.y(), hand.z(), 0.08D, 0D)
            .sound(Sounds.ENTITY_EXPERIENCE_ORB_PICKUP, 0.3F, 1.4F));
    return Outcome.INSTANT;
  }

  /**
   * Mends the held pickaxe from the bar progress above the player's current level, at Mending's two durability per
   * point, never past full durability.
   */
  private boolean drawBar(PlayerRef player, int level) {
    ItemRef pickaxe = player.inventory().mainHand();
    int spare = Experience.points(player) - pointsAtLevel(player.level());
    int spend = Math.min(Math.min(byLevel(getConfig().barPointsByLevel, level), spare),
        (pickaxe.damage() + DURABILITY_PER_POINT - 1) / DURABILITY_PER_POINT);
    if (spend <= 0 || !payExperienceCost(player, "experience", spend, () -> {
      Experience.setPoints(player, Experience.points(player) - spend);
      return true;
    })) {
      return false;
    }
    pickaxe.setDamage(Math.max(0, pickaxe.damage() - (DURABILITY_PER_POINT * spend)));
    player.inventory().setMainHand(pickaxe);
    return true;
  }

  /** The experience points it takes to reach {@code level} from nothing, by the vanilla curve. */
  private static int pointsAtLevel(int level) {
    long l = Math.max(0, level);
    long points = l <= 16 ? l * l + 6L * l : l <= 31 ? (5L * l * l - 81L * l + 720L) / 2L : (9L * l * l - 325L * l + 4440L) / 2L;
    return (int) Math.min(Integer.MAX_VALUE, points);
  }

  @ConfigDescription("A Mending pickaxe worn low pulls nearby experience orbs in, or mends from your partly filled bar.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Pull radius in blocks at levels 1, 2 and 3.", impact = "Higher values gather orbs from farther away.")
    int[] pullRadiusByLevel = {6, 8, 10};
    @ConfigDoc(value = "Most orbs pulled at once.", impact = "Higher values gather more orbs but move more entities.")
    int maxOrbs = 32;
    @ConfigDoc(value = "Share of the pickaxe's durability left at or below which it starts drawing experience.", impact = "Higher values mend earlier.")
    double lowShare = 0.25D;
    @ConfigDoc(value = "Most bar points spent per draw when no orbs are near, at levels 1, 2 and 3.", impact = "Higher values mend more from the bar.")
    int[] barPointsByLevel = {5, 8, 12};

    public Config() {
      cooldownMillisByLevel = new long[]{4500L, 3500L, 2500L};
    }
  }
}
