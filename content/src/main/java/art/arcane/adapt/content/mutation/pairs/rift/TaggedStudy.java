package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.GlowLayer;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.api.viewer.ViewerGlowPort;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryInsight;
import art.arcane.adapt.content.adaptation.discovery.InsightLens;
import art.arcane.adapt.content.adaptation.discovery.InsightTier;
import art.arcane.adapt.content.adaptation.rift.RiftEnderTaglock;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.viewer.GlowColor;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Rift leading Discovery, second ability: a creature you tag with Ender Taglock shows you its Insight readout and
 * stays outlined for you alone, through walls, for a while.
 */
public final class TaggedStudy extends PairAbility<TaggedStudy.Config> {
  private static final GlowLayer LAYER = new GlowLayer(Id.adapt("glow/rift_tagged_study"), 250);
  private static final DataKey<String> TAGLOCK = DataKey.adapt(RiftEnderTaglock.TARGET_KEY_NAME, DataCodecs.STRING);
  private final Map<UUID, Study> studies = playerState();

  public TaggedStudy(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glow_ink_sac"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().outlineTicksByLevel, level) * 50D, 0), 1);
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() && e.damager() instanceof PlayerRef player && e.entity() instanceof LivingRef target
        && player.isSneaking() && getActiveLevel(player) > 0 && carriesTaglock(player, target.uuid())) {
      fire(player, target, target.location(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    Study study = studies.remove(e.player().uuid());
    if (study != null) {
      ViewerGlowPort.current().unset(LAYER, study.target().uuid(), study.target().entityId(), e.player());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    PlayerRef player = use.player();
    if (target == null || !target.isValid() || target.isDead()) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().outlineTicksByLevel, use.level());
    String readout = InsightLens.actionBar(player, target, tier(player));
    if (MarkPort.current().renders(player)) {
      RiftFidelity.outline(player, "study", target, RiftFidelity.RIFT, ticks, true);
      MarkPort.current().entityText(RiftFidelity.MARKS, "study-panel", player, target, List.of(readout),
          MarkStyle.outline(RiftFidelity.TEAR), ticks);
      Study study = new Study(target, UUID.randomUUID());
      Study previous = studies.put(player.uuid(), study);
      if (previous != null) {
        ViewerGlowPort.current().unset(LAYER, previous.target().uuid(), previous.target().entityId(), player);
      }
      AdaptApi.scheduler().runEntity(player, () -> studies.remove(player.uuid(), study), ticks);
      return Outcome.lasting(target, ticks);
    }
    HudStatus.show(player, readout);
    ViewerGlowPort glow = ViewerGlowPort.current();
    Study previous = studies.get(player.uuid());
    if (previous != null && !previous.target().uuid().equals(target.uuid())) {
      glow.unset(LAYER, previous.target().uuid(), previous.target().entityId(), player);
    }
    Study study = new Study(target, UUID.randomUUID());
    studies.put(player.uuid(), study);
    glow.set(LAYER, target, player, GlowColor.LIGHT_PURPLE);
    AdaptApi.scheduler().runEntity(player, () -> end(player, study), ticks);
    return Outcome.lasting(target, ticks);
  }

  private void end(PlayerRef player, Study study) {
    if (studies.remove(player.uuid(), study)) {
      ViewerGlowPort.current().unset(LAYER, study.target().uuid(), study.target().entityId(), player);
    }
  }

  /** Insight's detail for the player's Insight level, the base readout without it. */
  private static InsightTier tier(PlayerRef player) {
    DiscoveryInsight insight = owned(DiscoveryInsight.ID, DiscoveryInsight.class);
    if (insight == null || !insight.isEnabled()) {
      return InsightTier.BASE;
    }
    int level = Mutations.level(insight, (Adaptation<?> a) -> a.getActiveLevel(player));
    return level <= 0 ? InsightTier.BASE : InsightTier.of(insight.getLevelPercent(level), true);
  }

  /** Whether a pearl Ender Taglock tagged with {@code target} is in the player's hands or inventory. */
  private static boolean carriesTaglock(PlayerRef player, UUID target) {
    String id = target.toString();
    if (tags(player.inventory().mainHand(), id) || tags(player.inventory().offHand(), id)) {
      return true;
    }
    for (ItemRef item : player.inventory().contents()) {
      if (tags(item, id)) {
        return true;
      }
    }
    return false;
  }

  private static boolean tags(ItemRef item, String target) {
    return ItemKinds.isItem(item) && RiftEnderTaglock.taglockKind(item)
        && target.equals(item.data().get(TAGLOCK));
  }

  private record Study(LivingRef target, UUID token) {
  }

  @ConfigDescription("A creature you tag with Ender Taglock shows its Insight readout and stays outlined for you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the tagged creature stays outlined, at levels 1, 2 and 3, in ticks.", impact = "Higher values keep the outline longer.")
    int[] outlineTicksByLevel = {200, 400, 600};
  }
}
