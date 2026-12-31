package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.CropGrowth;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SwordsDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

/** Swords leading Herbalism, third ability: a sword kill on grass or farmland grows the crops around the body a stage. */
public final class FedFurrows extends PairAbility<FedFurrows.Config> {
  private static final Id GRASS_BLOCK = Id.minecraft("grass_block");
  private static final Id FARMLAND = Id.minecraft("farmland");

  private final CropGrowth.Reserve reserve = new CropGrowth.Reserve(playerState());

  public FedFurrows(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("hay_block"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = SwordsKit.swordKiller(e);
    if (killer == null || getActiveLevel(killer) <= 0) {
      return;
    }
    LivingRef victim = e.entity();
    if (e.platformCancelled() || victim instanceof PlayerRef || Mutations.farmed(killer, victim)) {
      return;
    }
    BlockRef feet = victim.world().blockAt(victim.location());
    Id ground = feet.relative(BlockFace.DOWN).type();
    if (!GRASS_BLOCK.equals(ground) && !FARMLAND.equals(ground) && !FARMLAND.equals(feet.type())) {
      reserve.save(killer, byLevel(getConfig().storedByLevel, getActiveLevel(killer)));
      return;
    }
    fire(killer, null, victim.location(), false);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH)
  public void plant(PlayerInteractEvent event) {
    PlayerRef player = event.player();
    if (getActiveLevel(player) > 0) {
      reserve.spend(event, () -> fire(player, null, event.clickedBlock().center(), false, event));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Loc center = use.at();
    if (center == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int radius = (int) Math.round(byLevel(getConfig().radiusByLevel, use.level()));
    boolean stored = context(PlayerInteractEvent.class) != null;
    int grown = CropGrowth.spread(this, player, center, radius, getConfig().maxCrops, stored ? use.level() : 1);
    if (grown <= 0) {
      if (!stored) {
        reserve.save(player, byLevel(getConfig().storedByLevel, use.level()));
      }
      return Outcome.MISSED;
    }
    int sprouted = grown;
    cue(center.add(0, 0.5D, 0), new FxCue(SwordsDeclarations.CUE_FED_FURROWS, FxArgs.builder().number("radius", radius).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .particle(Particles.HAPPY_VILLAGER, Math.min(24, sprouted * 2), radius * 0.5D, 0.3D, radius * 0.5D, 0D, 0D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Sword kills on grass or farmland feed the surrounding crops. When no crops grow, store the pulse. Sneak and right-click a crop to spend it on the field.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Growth pulses saved from wild kills away from crops at each rank.", impact = "Higher values let a longer hunt feed the field.")
    int[] storedByLevel = {3, 5, 8};
    @ConfigDoc(value = "Radius around the body in which crops grow, in blocks, at levels 1, 2 and 3.", impact = "Higher values grow a wider field.")
    double[] radiusByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "Most crops one kill grows.", impact = "Higher values let a kill in a big field grow more.")
    int maxCrops = 48;
  }
}
