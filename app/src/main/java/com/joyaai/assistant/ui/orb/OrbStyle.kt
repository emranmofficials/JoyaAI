package com.joyaai.assistant.ui.orb

/**
 * 10 selectable futuristic Orb visual styles for Joya AI.
 */
enum class OrbStyle(
    val storageKey: String,
    val displayNameEn: String,
    val displayNameBn: String,
    val descBn: String
) {
    AURORA(
        storageKey = "aurora",
        displayNameEn = "Aurora Liquid Sphere",
        displayNameBn = "অরোরা লিকুইড",
        descBn = "স্মুথ প্লাজমা লিকুইড ওয়েভ ও অরোরা গ্লো"
    ),
    FIBONACCI(
        storageKey = "fibonacci",
        displayNameEn = "3D Fibonacci Neural",
        displayNameBn = "৭০০-ডট গোলক",
        descBn = "৭০০ ডটের থ্রিডি ঘূর্ণায়মান নিউরাল স্পেয়ার"
    ),
    QUANTUM(
        storageKey = "quantum",
        displayNameEn = "Quantum Orbital Rings",
        displayNameBn = "কোয়ান্টাম রিংস",
        descBn = "জাইরোস্কোপিক থ্রিডি ফোটন রিং ও কোর"
    ),
    VORTEX(
        storageKey = "vortex",
        displayNameEn = "Harmonic Sound Vortex",
        displayNameBn = "হারমোনিক ভর্টেক্স",
        descBn = "ভয়েস-সিঙ্কড ৪-স্তরের ওয়েভ রিং কোর"
    ),
    PRISM(
        storageKey = "prism",
        displayNameEn = "Crystal Cyber Prism",
        displayNameBn = "ক্রিস্টাল প্রিজম",
        descBn = "হীরক-স্বচ্ছ থ্রিডি জ্যামিতিক লাইট প্রিজম"
    ),
    REACTOR(
        storageKey = "reactor",
        displayNameEn = "Holo HUD Reactor",
        displayNameBn = "হলো HUD রিঅ্যাক্টর",
        descBn = "সাই-ফাই সেগমেন্টেড আর্ক ও ক্যালিব্রেশন কোর"
    ),
    SINGULARITY(
        storageKey = "singularity",
        displayNameEn = "Solar Singularity",
        displayNameBn = "ইভেন্ট হরাইজন",
        descBn = "ব্ল্যাক-হোল ও উজ্জ্বল অ্যাক্রেশন ডিস্ক"
    ),
    CONSTELLATION(
        storageKey = "constellation",
        displayNameEn = "Neural Constellation",
        displayNameBn = "নিউরাল মেশ",
        descBn = "থ্রিডি সিনাপ্টিক নক্ষত্র ও সিগন্যাল নেটওয়ার্ক"
    ),
    HELIX(
        storageKey = "helix",
        displayNameEn = "DNA Flux Helix",
        displayNameBn = "হেলিক্স কোর",
        descBn = "থ্রিডি ডাবল-হেলিক্স এনার্জি স্পাইরাল"
    ),
    MATRIX(
        storageKey = "matrix",
        displayNameEn = "Pulse Radar Matrix",
        displayNameBn = "সাইবার র‍্যাডার",
        descBn = "৩৬০° সাইবার র‍্যাডার ও রেডিয়াল ইকুয়ালাইজার"
    );

    companion object {
        val DEFAULT = AURORA

        fun fromStorage(raw: String?): OrbStyle {
            if (raw.isNullOrBlank()) return DEFAULT
            return entries.firstOrNull { it.storageKey.equals(raw.trim(), ignoreCase = true) } ?: DEFAULT
        }
    }
}
