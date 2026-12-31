package me.unknownskittle.saturnic.api.annotation;

import me.unknownskittle.saturnic.api.event.EventPriority;

import java.lang.annotation.*;

@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface SubscribeEvent {
    EventPriority priority() default EventPriority.NORMAL;
}
