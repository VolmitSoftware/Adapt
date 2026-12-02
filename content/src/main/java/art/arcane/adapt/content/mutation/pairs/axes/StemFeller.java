package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeFelling;
import art.arcane.adapt.content.adaptation.axe.upgraded.Timberfall;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import static art.arcane.adapt.api.world.BlockFlag.VEIN_MINED;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Axes leading Nether, first ability: a sneaking Timberfall swing at a crimson or warped stem fells the whole fungus.
 * Each stem adds Bark Hide absorption and Fire Resistance, up to a cap.
 */
public final class StemFeller extends PairAbility<StemFeller.Config> {
  private static final Id FIRE_RESISTANCE = Id.minecraft("fire_resistance");
  private static final Set<String> STEMS = Set.of("crimson_stem", "warped_stem", "crimson_hyphae", "warped_hyphae",
      "stripped_crimson_stem", "stripped_warped_stem", "stripped_crimson_hyphae", "stripped_warped_hyphae");
  private static final Set<String> CAP = Set.of("nether_wart_block", "warped_wart_block", "shroomlight",
      "weeping_vines", "weeping_vines_plant", "twisting_vines", "twisting_vines_plant");

  public StemFeller(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("crimson_stem"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().fireMillisPerStemByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().fireMillisCapByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    BlockRef origin = e.block();
    if (e.protectionProbe() || VEIN_MINED.get(origin) || !(BindingRoute.vanilla(player, AxesDeclarations.Bindings.VEINMINE) ? player.isSneaking() : BindingRoute.down(player, AxesDeclarations.Bindings.VEINMINE)) || !isStem(origin.type())
        || !ItemKinds.isAxe(player.inventory().mainHand()) || getActiveLevel(player) <= 0
        || AxesKit.level(player, Timberfall.ID) <= 0) {
      return;
    }
    fire(player, null, origin.location(), Mutations.farmed(origin), origin);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef origin = context(BlockRef.class);
    if (origin == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    List<BlockRef> fungus = flood(player, origin);
    int level = use.level();
    if (!AdaptApi.scheduler().runEntity(player, () -> fell(player, fungus, level), 1)) {
      return Outcome.MISSED;
    }
    return Outcome.INSTANT;
  }

  private void fell(PlayerRef player, List<BlockRef> fungus, int level) {
    if (!player.isOnline()) {
      return;
    }
    int stems = 1;
    if (ThrownPort.current().available() && !fungus.isEmpty()) {
      BlockRef base = fungus.get(0);
      AxeFelling.fall(player, base.location().add(0.5D, 0D, 0.5D), fungus.stream()
          .filter((BlockRef block) -> isStem(block.type()) || CAP.contains(block.type().path())).toList());
    }
    for (BlockRef block : fungus) {
      Id type = block.type();
      if (!isStem(type) && !CAP.contains(type.path())) {
        continue;
      }
      VEIN_MINED.add(block);
      try {
        if (ProtectionProbes.attemptBlockBreak(player, block) && isStem(type)) {
          stems++;
        }
      } finally {
        VEIN_MINED.remove(block);
      }
    }
    AxesKit.addBark(player, stems);
    EffectInstance current = player.effect(FIRE_RESISTANCE);
    long held = current == null ? 0L : current.durationTicks();
    long cap = byLevel(getConfig().fireMillisCapByLevel, level) / 50L;
    long next = Math.min(cap, held + stems * (byLevel(getConfig().fireMillisPerStemByLevel, level) / 50L));
    if (next > held) {
      player.addEffect(EffectInstance.of(FIRE_RESISTANCE, (int) next, 0));
    }
  }

  /** The stems, wart blocks, shroomlights and vines touching {@code origin}, within reach, at most the config's count. */
  private List<BlockRef> flood(PlayerRef player, BlockRef origin) {
    List<BlockRef> found = new ArrayList<>();
    Set<BlockRef> seen = new HashSet<>();
    Deque<BlockRef> open = new ArrayDeque<>();
    open.push(origin);
    seen.add(origin);
    int reach = getConfig().reach * getConfig().reach;
    while (!open.isEmpty() && found.size() < getConfig().maxBlocks) {
      BlockRef current = open.pop();
      for (int x = -1; x <= 1; x++) {
        for (int y = -1; y <= 1; y++) {
          for (int z = -1; z <= 1; z++) {
            BlockRef next = current.relative(x, y, z);
            int dx = next.x() - origin.x();
            int dy = next.y() - origin.y();
            int dz = next.z() - origin.z();
            Id type = next.type();
            if ((dx * dx) + (dy * dy) + (dz * dz) > reach || !(isStem(type) || CAP.contains(type.path()))
                || !seen.add(next) || !canBlockBreak(player, next.location())) {
              continue;
            }
            found.add(next);
            open.push(next);
          }
        }
      }
    }
    return found;
  }

  static boolean isStem(Id type) {
    return type.isMinecraft() && STEMS.contains(type.path());
  }

  @ConfigDescription("A sneaking Timberfall swing at a Nether stem fells the whole fungus; stems add bark and Fire Resistance.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Fire Resistance added per stem at levels 1, 2 and 3, in milliseconds.", impact = "Higher values build fire safety faster.")
    long[] fireMillisPerStemByLevel = {2_000L, 3_000L, 5_000L};
    @ConfigDoc(value = "Most Fire Resistance the stems can stack at levels 1, 2 and 3, in milliseconds.", impact = "Higher values allow longer Nether runs.")
    long[] fireMillisCapByLevel = {15_000L, 30_000L, 45_000L};
    @ConfigDoc(value = "Blocks from the cut stem the fungus is followed.", impact = "Higher values fell larger fungi, at more cost.")
    int reach = 8;
    @ConfigDoc(value = "Most blocks felled per fungus.", impact = "Higher values fell larger fungi, at more cost.")
    int maxBlocks = 160;
  }
}
