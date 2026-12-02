package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.brewing.BrewingDoses;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Architect leading Brewing, first ability: sneak-place blocks with a splash or lingering potion in the off hand and
 * the brew sets into them; every creature standing on one gets its effect, refreshed every two seconds.
 */
public final class TincturedMortar extends PairAbility<TincturedMortar.Config> {
  private static final DataKey<Integer> SET = DataKey.adapt("tinctured-mortar-set", DataCodecs.INT);
  private static final Id GLASS_BOTTLE = Id.minecraft("glass_bottle");
  private static final Rgb STAIN = Rgb.of(0x8A4FA0);
  private final Map<BlockRef, Tincture> tinctured = new ConcurrentHashMap<>();

  public TincturedMortar(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lingering_potion"));
    setInterval(2000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().blocksByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().lastsMillisByLevel, level), 0), 2);
  }

  /** One tinctured block: its owner, the effects it gives and when it runs dry. */
  record Tincture(UUID owner, List<EffectInstance> effects, long untilMillis) {
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    PlayerRef player = e.player();
    ItemRef off = player.inventory().offHand();
    if (!(!BindingRoute.vanilla(player, ArchitectDeclarations.BIND_SNEAK_PLACE) ? BindingRoute.down(player, ArchitectDeclarations.BIND_SNEAK_PLACE) : player.isSneaking()) || e.hand() != Hand.MAIN_HAND || !thrown(off)
        || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, e.block().center(), false, e);
  }

  @Override
  public void onTick() {
    if (tinctured.isEmpty()) {
      return;
    }
    long now = System.currentTimeMillis();
    for (Map.Entry<BlockRef, Tincture> entry : List.copyOf(tinctured.entrySet())) {
      BlockRef block = entry.getKey();
      Tincture tincture = entry.getValue();
      if (tincture.untilMillis() < now || block.isAir()) {
        tinctured.remove(block, tincture);
        continue;
      }
      if (!block.world().isChunkLoaded(block.x() >> 4, block.z() >> 4)) {
        continue;
      }
      AdaptApi.scheduler().runAt(block.location(), () -> soak(block, tincture));
    }
  }

  private void soak(BlockRef block, Tincture tincture) {
    Box above = Box.around(block.center().position().add(0D, 0.9D, 0D), 0.5D, 0.45D, 0.5D);
    int ticks = (int) (getConfig().refreshMillis / 50L) + 20;
    for (EntityRef entity : block.world().entitiesIn(above, (EntityRef candidate) -> candidate instanceof LivingRef)) {
      LivingRef living = (LivingRef) entity;
      AdaptApi.scheduler().runEntity(living, () -> {
        for (EffectInstance effect : tincture.effects()) {
          living.addEffect(EffectInstance.of(effect.type(), ticks, effect.amplifier()));
        }
      });
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockPlaceEvent e = context(BlockPlaceEvent.class);
    PlayerRef player = use.player();
    ItemRef off = player.inventory().offHand();
    Optional<PotionContents> contents = off == null ? Optional.empty() : off.potionContents();
    if (e == null || contents.isEmpty() || tinctured.size() >= getConfig().maxBlocks) {
      return Outcome.MISSED;
    }
    List<EffectInstance> effects = new ArrayList<>(BrewingDoses.effects(contents.get()));
    if (effects.isEmpty()) {
      return Outcome.MISSED;
    }
    tinctured.put(e.block(), new Tincture(player.uuid(), List.copyOf(effects),
        System.currentTimeMillis() + byLevel(getConfig().lastsMillisByLevel, use.level())));
    int set = (off.data().get(SET) == null ? 0 : off.data().get(SET)) + 1;
    if (set >= byLevel(getConfig().blocksByLevel, use.level())) {
      if (off.amount() > 1) {
        off.setAmount(off.amount() - 1);
        off.data().remove(SET);
        player.inventory().setOffHand(off);
        Erasing.give(player, AdaptApi.platform().host().items().create(GLASS_BOTTLE, 1), e.block());
      } else {
        player.inventory().setOffHand(AdaptApi.platform().host().items().create(GLASS_BOTTLE, 1));
      }
    } else {
      off.data().set(SET, set);
      player.inventory().setOffHand(off);
    }
    Rgb stain = contents.get().color() == null ? STAIN : contents.get().color();
    cue(e.block().center(), new FxCue(ArchitectDeclarations.Cues.TINCTURE_STAIN, FxArgs.builder().color("color", stain).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
        .burst(Particles.WITCH, 6, 0.4D)
        .sound(Sounds.BLOCK_BREWING_STAND_BREW, 0.5F, 1.4F));
    return Outcome.INSTANT;
  }

  private static boolean thrown(ItemRef item) {
    return item != null && !item.isEmpty()
        && (item.type().equals(Id.minecraft("splash_potion")) || item.type().equals(Id.minecraft("lingering_potion")));
  }

  @ConfigDescription("Sneak-placed blocks take the brew in your off hand and give its effect to creatures standing on them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks one potion sets into at levels 1, 2 and 3.", impact = "Higher values stretch a potion over more blocks.")
    int[] blocksByLevel = {4, 6, 8};
    @ConfigDoc(value = "How long a block keeps the brew at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep floors brewed longer.")
    long[] lastsMillisByLevel = {20_000L, 40_000L, 60_000L};
    @ConfigDoc(value = "How often creatures on a block get its effect again, in milliseconds.", impact = "Lower values refresh effects sooner.")
    long refreshMillis = 2_000L;
    @ConfigDoc(value = "Most brewed blocks on the server at once.", impact = "Higher values allow more brewed floors at more cost.")
    int maxBlocks = 256;
  }
}
