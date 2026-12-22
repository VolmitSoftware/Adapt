package art.arcane.adapt.content.mutation.pairs.brewing;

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
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowables;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHarvest;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismReplant;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.LingeringPotionSplashEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Brewing leading Herbalism, third ability: a Harming splash you brewed that bursts over ripe crops reaps every one
 * in reach, replants each from its own seeds and sends the harvest to your inventory.
 */
public final class ReapingSplash extends PairAbility<ReapingSplash.Config> {
  private static final List<Id> SCYTHE = List.of(Brews.INSTANT_DAMAGE);
  private static final int FLIGHTS_PER_CROP = 3;

  public ReapingSplash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("golden_hoe"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    PlayerRef thrower = e.isCancelled() ? null : Brews.brewerThrew(e.potion(), e.item());
    if (thrower != null && getActiveLevel(thrower) > 0 && Brews.carries(e.effects(), SCYTHE)) {
      fire(thrower, null, e.potion().location(), false, new Sweep(e.potion().location()));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(LingeringPotionSplashEvent e) {
    PlayerRef thrower = e.isCancelled() ? null : Brews.brewerThrew(e.potion(), e.item());
    if (thrower != null && getActiveLevel(thrower) > 0 && Brews.carries(Brews.effects(e.item()), SCYTHE)) {
      fire(thrower, null, e.cloud().location(), false, new Sweep(e.cloud().location()));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Sweep sweep = context(Sweep.class);
    if (sweep == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double radius = byLevel(getConfig().radiusByLevel, use.level());
    List<BlockRef> ripe = ripe(sweep.at(), radius);
    if (ripe.isEmpty()) {
      return Outcome.MISSED;
    }
    int per = Math.max(1, getConfig().cropsPerTick);
    int reaped = 0;
    for (int start = 0, batchNo = 0; start < ripe.size(); start += per, batchNo++) {
      List<BlockRef> batch = List.copyOf(ripe.subList(start, Math.min(ripe.size(), start + per)));
      if (batchNo == 0) {
        reaped = reap(player, batch);
      } else {
        AdaptApi.scheduler().runAt(batch.getFirst().location(), () -> reap(player, batch), batchNo);
      }
    }
    if (reaped == 0) {
      return Outcome.MISSED;
    }
    cue(sweep.at(), new FxCue(BrewingDeclarations.Cues.REAPING_SPLASH, FxArgs.builder().number("radius", radius)
            .color("color", SkillMaterial.HERBALISM_POLLEN).build()),
        FxPriority.AMBIENT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .particle(Particles.HAPPY_VILLAGER, 14, radius * 0.5D, 0.3D, radius * 0.5D, 0D, 0D)
            .sound(Id.minecraft("block.crop.break"), 0.8F, 1.0F)
            .sound(Id.minecraft("item.hoe.till"), 0.7F, 1.1F));
    addStat(player, "brewing.reaping-splash.crops", ripe.size());
    return Outcome.QUIET;
  }

  /** Ripe crops within {@code radius} over the configured layers, nearest the burst first. */
  private List<BlockRef> ripe(Loc at, double radius) {
    WorldRef world = at.world();
    int reach = (int) Math.ceil(radius);
    int half = getConfig().layers / 2;
    List<BlockRef> crops = new ArrayList<>();
    for (int dx = -reach; dx <= reach; dx++) {
      for (int dz = -reach; dz <= reach; dz++) {
        if (dx * dx + dz * dz > radius * radius) {
          continue;
        }
        for (int dy = -half; dy <= half; dy++) {
          BlockRef block = world.blockAt(at.blockX() + dx, at.blockY() + dy, at.blockZ() + dz);
          if (reapable(block)) {
            crops.add(block);
          }
        }
      }
    }
    crops.sort(Comparator.comparingDouble((BlockRef block) -> block.center().distanceSquared(at)));
    return crops;
  }

  private static boolean reapable(BlockRef block) {
    return HerbalismGrowables.isCrop(block.type()) && !block.type().path().endsWith("_stem")
        && HerbalismHarvest.isMature(block);
  }

  /** Harvests and replants each crop as the player; the produce goes straight to their inventory. */
  private int reap(PlayerRef player, List<BlockRef> crops) {
    HerbalismHarvest harvest = new HerbalismHarvest(this, HerbalismReplant.MATERIALS,
        (BlockRef grown) -> !Mutations.farmedHarvest(grown), (PlayerRef p, boolean replanted) -> {
        });
    ItemRef tool = player.inventory().mainHand().copy();
    int reaped = 0;
    for (BlockRef crop : crops) {
      if (reapable(crop) && harvest.harvest(player, crop, tool, (List<ItemRef> items) -> pocket(player, crop, items))) {
        reaped++;
      }
    }
    return reaped;
  }

  private void pocket(PlayerRef player, BlockRef crop, List<ItemRef> items) {
    int flights = 0;
    for (ItemRef item : items) {
      if (!ItemKinds.isItem(item) || item.amount() <= 0) {
        continue;
      }
      if (flights++ < FLIGHTS_PER_CROP) {
        Brews.fly(item, crop.center(), player);
      }
      List<ItemRef> overflow = player.inventory().addItem(item);
      if (overflow != null) {
        for (ItemRef rest : overflow) {
          player.world().dropItem(player.location().position(), rest);
        }
      }
    }
  }

  private record Sweep(Loc at) {
  }

  @ConfigDescription("A Harming splash you brewed that bursts over ripe crops reaps and replants them and sends the harvest to you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Radius ripe crops are reaped within at levels 1, 2 and 3, in blocks.", impact = "Higher values reap more of a field.")
    double[] radiusByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Layers reaped, centred on the burst.", impact = "Higher values reach crops on terraces above and below.")
    int layers = 5;
    @ConfigDoc(value = "Most crops reaped in one tick.", impact = "Higher values finish a big field faster at more cost.")
    int cropsPerTick = 64;
  }
}
