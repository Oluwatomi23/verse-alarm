package com.danielokedara.versealarm;

import java.util.Random;

/** Words used in the spoken morning devotion. */
public final class Devotion {
    private Devotion() {}

    public static String greeting(String name) {
        return "Good morning" + (name == null || name.isEmpty() ? "" : ", " + name)
                + ". Welcome to the morning devotion for today.";
    }

    public static final String[] HYMN_INTROS = {
            "Let us begin by lifting our hearts to God in worship.",
            "Let us open this morning with a hymn of praise.",
            "Before we hear God's word, let us worship Him in song.",
            "Let us prepare our hearts with a hymn.",
    };

    public static final String[] PRAYER_ENCOURAGEMENTS = {
            "A prayerless Christian is a powerless Christian. Let us commit this day into God's hands.",
            "Jesus Himself rose early to pray, and He encourages us to pray without ceasing. Let us pray.",
            "Prayer is the key that opens the day and the lock that secures the night. Let us bring this day before God.",
            "The Bible says, be careful for nothing, but in everything by prayer and supplication, let your requests be made known unto God. Let us pray.",
            "Seven days without prayer makes one weak. Let us draw strength from God this morning.",
            "The effectual, fervent prayer of a righteous man availeth much. Let us pray with faith.",
            "Before you face the world, face the Father. Let us commit this day into His hands.",
            "God is not far away. He is as close as a whispered prayer. Let us talk to Him now.",
            "When we work, we work. When we pray, God works. Let us invite Him into this day.",
            "Cast all your care upon Him, for He careth for you. Let us lay this day at His feet.",
            "Every great move of God begins on our knees. Let us pray.",
            "Jesus said, ask, and it shall be given you; seek, and ye shall find. Let us come boldly before the throne of grace.",
            "Prayer does not prepare us for the greater work; prayer is the greater work. Let us pray.",
            "The day goes better when it begins with God. Let us commit our plans to Him.",
    };

    public static final String[] GENERIC_PRAYERS = {
            "Father, thank You for the gift of a new day. Guide my steps, guard my heart, and help me to walk in Your love.",
            "Lord, I give You this day. Fill me with Your peace, lead me by Your Spirit, and use me for Your glory.",
            "Heavenly Father, thank You for Your word this morning. Help me to live it out in everything I say and do.",
            "Lord Jesus, be my strength today. Where I am weak, be strong in me; where I am unsure, show me the way.",
            "Father, cover my family and me with Your protection today. Let Your favour go before us in all we do.",
            "Lord, open my eyes to the people You place in my path today, and help me to show them Your kindness.",
    };

    public static final String[] CLOSINGS = {
            "Into Your hands we commit this day. In Jesus' mighty name we pray. Amen.",
            "We commit this day into Your hands, Lord. In the name of Jesus. Amen.",
            "Let Your will be done in us today. In Jesus' precious name. Amen.",
    };

    public static String pick(String[] list, Random r) {
        return list[r.nextInt(list.length)];
    }

    /** Voice styles: speech-rate factor, pitch, pause factor. */
    public static final String[] STYLE_NAMES = {"Calm", "Energetic", "Deep & strong", "Dramatic"};
    private static final float[][] STYLES = {
            {1.0f, 1.0f, 1.0f},
            {1.12f, 1.08f, 0.8f},
            {0.95f, 0.78f, 1.1f},
            {0.85f, 0.9f, 1.7f},
    };

    public static float rateFactor(int style) { return STYLES[clamp(style)][0]; }

    public static float pitch(int style) { return STYLES[clamp(style)][1]; }

    public static float pauseFactor(int style) { return STYLES[clamp(style)][2]; }

    private static int clamp(int s) { return Math.max(0, Math.min(STYLES.length - 1, s)); }
}
