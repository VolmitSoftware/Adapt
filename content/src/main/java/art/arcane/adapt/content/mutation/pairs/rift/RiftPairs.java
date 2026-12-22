package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.platform.value.Id;

import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.PairStateCleanup;
import art.arcane.adapt.content.mutation.signature.ChorusOrchard;
import art.arcane.adapt.content.mutation.signature.Waystones;
import art.arcane.adapt.platform.value.Id;

/** The abilities of the mutations Rift leads. */
public final class RiftPairs {
  private RiftPairs() {
  }

  /** A block's {@code breakSound} with its trailing {@code .break} swapped for {@code .<event>}, such as block.sand.fall. */
  public static Id blockSound(Id breakSound, String event) {
    String path = breakSound.path();
    String base = path.endsWith(".break") ? path.substring(0, path.length() - ".break".length()) : path;
    return Id.of(breakSound.namespace(), base + "." + event);
  }

  public static void register(ContentRegistrar registrar) {
    registrar.listener(new PairStateCleanup(RiftGateTimings::forget, RiftGateTimings::clear));
    PairAbility.register(registrar, "rift", "excavation", AbilitySlot.THIRD, EarthboundPearl::new);
    PairAbility.register(registrar, "rift", "herbalism", AbilitySlot.FIRST, ChorusOrchard::new);
    PairAbility.register(registrar, "rift", "discovery", AbilitySlot.FIRST, Waystones::new);
    PairAbility.register(registrar, "rift", "blocking", AbilitySlot.SECOND, RiftWall::new);
    PairAbility.register(registrar, "rift", "blocking", AbilitySlot.THIRD, SteppingBetween::new);
    PairAbility.register(registrar, "rift", "crafting", AbilitySlot.FIRST, VoidCompactor::new);
    PairAbility.register(registrar, "rift", "crafting", AbilitySlot.THIRD, VoidReturn::new);
    PairAbility.register(registrar, "rift", "tragoul", AbilitySlot.SECOND, VoidOssuary::new);
    PairAbility.register(registrar, "rift", "tragoul", AbilitySlot.THIRD, BankedGlobes::new);
    PairAbility.register(registrar, "rift", "brewing", AbilitySlot.SECOND, SlowDrip::new);
    PairAbility.register(registrar, "rift", "enchanting", AbilitySlot.THIRD, VoidGrind::new);
    PairAbility.register(registrar, "rift", "kinetics", AbilitySlot.SECOND, SlingshotBlink::new);
    PairAbility.register(registrar, "rift", "ranged", AbilitySlot.SECOND, BlinkDraw::new);
    PairAbility.register(registrar, "rift", "unarmed", AbilitySlot.FIRST, BlinkJab::new);
    PairAbility.register(registrar, "rift", "unarmed", AbilitySlot.SECOND, PhaseDodge::new);
    PairAbility.register(registrar, "rift", "seaborne", AbilitySlot.FIRST, DeepBlink::new);
    PairAbility.register(registrar, "rift", "seaborne", AbilitySlot.THIRD, SurfaceShift::new);
    PairAbility.register(registrar, "rift", "agility", AbilitySlot.FIRST, RunningBlink::new);
    PairAbility.register(registrar, "rift", "excavation", AbilitySlot.SECOND, BlinkBurrow::new);
    PairAbility.register(registrar, "rift", "hunter", AbilitySlot.FIRST, PredatorBlink::new);
    PairAbility.register(registrar, "rift", "stealth", AbilitySlot.FIRST, GhostWake::new);
    PairAbility.register(registrar, "rift", "axes", AbilitySlot.SECOND, NextInLine::new);
    PairAbility.register(registrar, "rift", "swords", AbilitySlot.FIRST, ThroughCut::new);
    PairAbility.register(registrar, "rift", "taming", AbilitySlot.FIRST, PackStep::new);
    PairAbility.register(registrar, "rift", "taming", AbilitySlot.SECOND, VoidRations::new);
    PairAbility.register(registrar, "rift", "blocking", AbilitySlot.FIRST, BlinkBulwark::new);
    PairAbility.register(registrar, "rift", "tragoul", AbilitySlot.FIRST, ServantGate::new);
    PairAbility.register(registrar, "rift", "architect", AbilitySlot.FIRST, SkyFooting::new);
    PairAbility.register(registrar, "rift", "brewing", AbilitySlot.FIRST, TruePour::new);
    PairAbility.register(registrar, "rift", "brewing", AbilitySlot.THIRD, LeftBehind::new);
    PairAbility.register(registrar, "rift", "chronos", AbilitySlot.FIRST, BlinkWake::new);
    PairAbility.register(registrar, "rift", "enchanting", AbilitySlot.FIRST, LapisRift::new);
    PairAbility.register(registrar, "rift", "enchanting", AbilitySlot.SECOND, OrbRift::new);
    PairAbility.register(registrar, "rift", "kinetics", AbilitySlot.FIRST, ArrivalShock::new);
    PairAbility.register(registrar, "rift", "excavation", AbilitySlot.FIRST, CraterLanding::new);
    PairAbility.register(registrar, "rift", "axes", AbilitySlot.FIRST, SplittingArrival::new);
    PairAbility.register(registrar, "rift", "golemancy", AbilitySlot.FIRST, RetinueRift::new);
    PairAbility.register(registrar, "rift", "pickaxe", AbilitySlot.SECOND, OreTaglock::new);
    PairAbility.register(registrar, "rift", "chronos", AbilitySlot.THIRD, SecondHand::new);
    PairAbility.register(registrar, "rift", "kinetics", AbilitySlot.THIRD, AnchorRift::new);
    PairAbility.register(registrar, "rift", "axes", AbilitySlot.THIRD, HatchetDoor::new);
    PairAbility.register(registrar, "rift", "discovery", AbilitySlot.SECOND, HorizonLeap::new);
    PairAbility.register(registrar, "rift", "golemancy", AbilitySlot.SECOND, TaglockSwap::new);
    PairAbility.register(registrar, "rift", "chronos", AbilitySlot.SECOND, TakenBack::new);
    PairAbility.register(registrar, "rift", "agility", AbilitySlot.SECOND, SlipThrough::new);
    PairAbility.register(registrar, "rift", "nether", AbilitySlot.FIRST, ShortcutThroughHell::new);
    PairAbility.register(registrar, "rift", "architect", AbilitySlot.SECOND, MortarMark::new);
    PairAbility.register(registrar, "rift", "crafting", AbilitySlot.SECOND, ConduitCrafter::new);
    PairAbility.register(registrar, "rift", "seaborne", AbilitySlot.SECOND, SalvagePortkey::new);
    PairAbility.register(registrar, "rift", "golemancy", AbilitySlot.THIRD, RemoteCargo::new);
    PairAbility.register(registrar, "rift", "ranged", AbilitySlot.FIRST, QuiverRift::new);
    PairAbility.register(registrar, "rift", "unarmed", AbilitySlot.THIRD, KnuckleStash::new);
    PairAbility.register(registrar, "rift", "stealth", AbilitySlot.SECOND, HushedMagnet::new);
    PairAbility.register(registrar, "rift", "discovery", AbilitySlot.THIRD, FarGlance::new);
    PairAbility.register(registrar, "rift", "herbalism", AbilitySlot.SECOND, SeedSupply::new);
    PairAbility.register(registrar, "rift", "nether", AbilitySlot.SECOND, LavaCatch::new);
    PairAbility.register(registrar, "rift", "swords", AbilitySlot.THIRD, BleedingPull::new);
    PairAbility.register(registrar, "rift", "taming", AbilitySlot.THIRD, PetAnchor::new);
    PairAbility.register(registrar, "rift", "pickaxe", AbilitySlot.FIRST, BurrowingPearl::new);
    PairAbility.register(registrar, "rift", "pickaxe", AbilitySlot.THIRD, PetrifiedEscape::new);
    PairAbility.register(registrar, "rift", "architect", AbilitySlot.THIRD, BeatTheBounds::new);
    PairAbility.register(registrar, "rift", "ranged", AbilitySlot.THIRD, BankedPearl::new);
    PairAbility.register(registrar, "rift", "agility", AbilitySlot.THIRD, Skywalk::new);
    PairAbility.register(registrar, "rift", "hunter", AbilitySlot.SECOND, TrailPearl::new);
    PairAbility.register(registrar, "rift", "hunter", AbilitySlot.THIRD, CorneredVoid::new);
    PairAbility.register(registrar, "rift", "stealth", AbilitySlot.THIRD, VoidFade::new);
    PairAbility.register(registrar, "rift", "herbalism", AbilitySlot.THIRD, ChorusEscape::new);
    PairAbility.register(registrar, "rift", "nether", AbilitySlot.THIRD, MoltenRebound::new);
    PairAbility.register(registrar, "rift", "swords", AbilitySlot.SECOND, PartingCut::new);
  }
}
