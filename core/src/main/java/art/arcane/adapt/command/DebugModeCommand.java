package art.arcane.adapt.command;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** A command a player runs only in debug mode: help and completion list it to the console and to players in that mode. */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
@interface DebugModeCommand {
}
