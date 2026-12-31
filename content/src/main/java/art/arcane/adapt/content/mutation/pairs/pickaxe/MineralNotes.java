package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.world.BlockScan;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeQuarrySense;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeVein;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pickaxes leading Discovery, second ability: mining an ore studies its kind. Once a kind is studied, every Quarry
 * Sense scan reaches farther for it, outlines its whole vein and ranks it first among the markers. Progress is kept
 * for good in the player's mutation data.
 */
public final class MineralNotes extends PairAbility<MineralNotes.Config> {
  private static final Id PAGE_TURN = Sounds.ITEM_BOOK_PAGE_TURN;
  private static final int MAX_SCAN_SAMPLES = 2048;
  /** Matches the far pass gathers per vein it may show, since several matches can be one vein. */
  private static final int RULE_OVERSCAN = 4;
  private final MutationStore.PlayerSlot<List<String>> notes = MutationStore.player(this, "notes", DataCodecs.STRING_LIST, 1024);
  private Subscription rule = Subscription.NONE;
  private Subscription scans = Subscription.NONE;

  public MineralNotes(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("writable_book"));
    requires(PickaxeSignals.QUARRY_SENSE);
  }

  @Override
  protected void onRuntimeActivated() {
    rule.cancel();
    scans.cancel();
    rule = PickaxeQuarrySense.extendMatches(new PickaxeQuarrySense.MatchRule() {
      @Override
      public boolean matches(PlayerRef player, Id block) {
        return studied(player, block);
      }

      @Override
      public int priority(PlayerRef player, Id block) {
        return 1;
      }
    });
    scans = PickaxeQuarrySense.onScan(this::on);
  }

  @Override
  public void unregister() {
    rule.cancel();
    scans.cancel();
    rule = Subscription.NONE;
    scans = Subscription.NONE;
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachFactorByLevel, level), 2) + "x", 1);
  }

  /** The study group of an ore block, or null when its kind cannot be studied. */
  private @Nullable String kind(Id block) {
    String family = PickaxeVein.veinFamily(block).path();
    for (String known : getConfig().studyKinds) {
      if (known.equals(family)) {
        return family;
      }
    }
    return null;
  }

  private int need(String kind) {
    String[] kinds = getConfig().studyKinds;
    for (int index = 0; index < kinds.length; index++) {
      if (kinds[index].equals(kind)) {
        return Math.max(1, getConfig().studyCounts[Math.min(index, getConfig().studyCounts.length - 1)]);
      }
    }
    return Integer.MAX_VALUE;
  }

  private Map<String, Integer> read(PlayerRef player) {
    Map<String, Integer> counts = new LinkedHashMap<>();
    for (String entry : notes.getOr(player, List::of)) {
      int split = entry.indexOf('=');
      if (split > 0) {
        try {
          counts.put(entry.substring(0, split), Integer.parseInt(entry.substring(split + 1)));
        } catch (NumberFormatException ignored) {
          // a damaged entry is dropped and counted again from zero
        }
      }
    }
    return counts;
  }

  private void write(PlayerRef player, Map<String, Integer> counts) {
    List<String> entries = new ArrayList<>();
    counts.forEach((String kind, Integer count) -> entries.add(kind + "=" + count));
    notes.set(player, entries);
  }

  /** Whether the player has mined enough of this ore's kind, with this ability active. */
  boolean studied(PlayerRef player, Id block) {
    String kind = kind(block);
    return kind != null && getActiveLevel(player) > 0 && read(player).getOrDefault(kind, 0) >= need(kind);
  }

  /** Ore blocks of this kind the player has mined so far, capped at what studying needs. */
  int progress(PlayerRef player, Id block) {
    String kind = kind(block);
    return kind == null ? 0 : read(player).getOrDefault(kind, 0);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (e.protectionProbe() || getActiveLevel(player) <= 0) {
      return;
    }
    PickaxeSignals.clearShown(this, e);
    String kind = kind(e.block().type());
    if (kind == null || !PickaxeSignals.ownNaturalBreak(e)) {
      return;
    }
    Map<String, Integer> counts = read(player);
    int need = need(kind);
    int before = counts.getOrDefault(kind, 0);
    if (before >= need) {
      return;
    }
    int after = before + 1;
    counts.put(kind, after);
    write(player, counts);
    int step = Math.max(1, getConfig().stepPercent);
    int percentBefore = before * 100 / need / step;
    int percentAfter = after * 100 / need / step;
    if (percentAfter > percentBefore || after >= need) {
      announce(player, e.block(), kind, Math.min(100, after * 100 / need), after >= need);
    }
  }

  private void announce(PlayerRef player, BlockRef block, String kind, int percent, boolean studied) {
    String name = Format.capitalizeWords(kind.replace("_ore", "").replace('_', ' '));
    String key = PairMessages.signatureKey(getSlot()) + (studied ? ".studied" : ".progress");
    HudStatus.show(player, Text.key(key).with("kind", name).with("percent", percent).resolve(player));
    cue(block.center(), new FxCue(PickaxesDeclarations.CUE_MINERAL_NOTES, FxArgs.builder().integer("percent", percent)
            .flag("studied", studied).build()), FxPriority.TRAIL, FxKind.FUNCTIONAL, player,
        (FxEmitter fallback) -> fallback.sound(PAGE_TURN, 0.6F, studied ? 1.3F : 1F));
  }

  private void on(PickaxeQuarrySense.Scan scan) {
    PlayerRef player = scan.player();
    if (getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, player.location(), false, scan);
  }

  @Override
  public Outcome run(BlockUse use) {
    PickaxeQuarrySense.Scan scan = context(PickaxeQuarrySense.Scan.class);
    if (scan == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Config config = getConfig();
    int outlined = 0;
    for (BlockScan.Match match : scan.matches()) {
      if (studied(player, match.block())) {
        outlined += outlineVein(player, scan.world(), match, scan.expiresAt());
      }
    }
    int reach = (int) Math.round(scan.radius() * byLevel(config.reachFactorByLevel, use.level()));
    if (reach <= scan.radius() || !anyStudied(player)) {
      return outlined > 0 ? Outcome.QUIET : Outcome.MISSED;
    }
    far(player, scan, reach);
    cue(player.location(), new FxCue(PickaxesDeclarations.CUE_MINERAL_NOTES, FxArgs.builder().number("reach", reach).build()),
        FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, player, (FxEmitter fallback) -> fallback
            .particle(Particles.ENCHANT, 10, 0, 1D, 0, 0.4D, 0.2D)
            .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.5F, 0.8F));
    return Outcome.QUIET;
  }

  private boolean anyStudied(PlayerRef player) {
    Map<String, Integer> counts = read(player);
    for (String kind : getConfig().studyKinds) {
      if (counts.getOrDefault(kind, 0) >= need(kind)) {
        return true;
      }
    }
    return false;
  }

  /** The second pass: the shell between the scan's own radius and its reach, for studied kinds only. */
  private void far(PlayerRef player, PickaxeQuarrySense.Scan scan, int reach) {
    Config config = getConfig();
    double inner = (double) scan.radius() * scan.radius();
    BlockScan.around(player.location())
        .radius(reach)
        .denseRadius(0)
        .maxSamples(Math.min(MAX_SCAN_SAMPLES, Math.max(1, config.shellChecks)))
        .maxResults(Math.max(1, config.shellVeins * RULE_OVERSCAN))
        .matching((Id block) -> studied(player, block))
        .onComplete((BlockScan.Result result) -> AdaptApi.scheduler().runEntity(player, () -> {
          if (!player.isOnline() || !player.world().uid().equals(result.world().uid())) {
            return;
          }
          int veins = 0;
          for (BlockScan.Match match : result.matches()) {
            if (veins >= config.shellVeins) {
              break;
            }
            if (match.distanceSquared() > inner && outlineVein(player, result.world(), match, scan.expiresAt()) > 0) {
              veins++;
            }
          }
        }))
        .build()
        .submit(this, player.uuid());
  }

  /** Outlines the whole vein around {@code match} until {@code expiresAt}; the blocks shown. */
  private int outlineVein(PlayerRef player, WorldRef world, BlockScan.Match match, long expiresAt) {
    BlockRef origin = world.blockAt(match.x(), match.y(), match.z());
    if (!origin.type().equals(match.block())) {
      return 0;
    }
    int ticks = (int) Math.max(20L, (expiresAt - AdaptApi.clock().millis()) / 50L);
    List<BlockRef> vein = new ArrayList<>(PickaxeVein.siblings(this, player, origin, getConfig().veinRadius, getConfig().veinCap));
    vein.add(origin);
    int count = 0;
    for (BlockRef block : vein) {
      Rgb color = PickaxeQuarrySense.oreColor(block.type());
      if (PickaxeQuarrySense.showOre(this, player, block.location(), block.type(), color, ticks)) {
        count++;
      }
    }
    return count;
  }

  @ConfigDescription("Mining an ore kind enough studies it. Quarry Sense then finds studied ores farther away and outlines their whole vein.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ore kinds that can be studied, as vanilla block names without the deepslate prefix.", impact = "Adding a kind lets it be studied; removing one stops it.")
    String[] studyKinds = {"coal_ore", "copper_ore", "iron_ore", "redstone_ore", "lapis_ore", "nether_quartz_ore",
        "nether_gold_ore", "gold_ore", "emerald_ore", "diamond_ore", "ancient_debris"};
    @ConfigDoc(value = "Blocks of each study kind that must be mined to study it, in the same order as the kinds.", impact = "Higher values make studying take longer.")
    int[] studyCounts = {64, 64, 64, 64, 64, 64, 64, 32, 32, 16, 16};
    @ConfigDoc(value = "Times a Quarry Sense scan reaches for studied ores at levels 1, 2 and 3.", impact = "Higher values find studied ores farther away.")
    double[] reachFactorByLevel = {1.5D, 1.75D, 2D};
    @ConfigDoc(value = "World blocks the far pass reads per scan.", impact = "Higher values find more distant ore but cost more; capped at 2048.")
    int shellChecks = 2048;
    @ConfigDoc(value = "Study progress, in percent of the total, between action bar notes.", impact = "Lower values note progress more often.")
    int stepPercent = 20;
    @ConfigDoc(value = "Most veins the far pass outlines per scan.", impact = "Higher values show more far veins.")
    int shellVeins = 8;
    @ConfigDoc(value = "Most blocks of one vein outlined.", impact = "Higher values outline bigger veins whole.")
    int veinCap = 48;
    @ConfigDoc(value = "Blocks from the found ore a vein is followed.", impact = "Higher values follow a vein farther.")
    int veinRadius = 8;
  }
}
