package com.blkwp.lockdown.privilege

enum class PrivilegeMode(val label: String, val subtitle: String) {
    STANDARD(
        label = "Standard (No Root)",
        subtitle = "Local VPN firewall + notification suppressor + launch blocker"
    ),
    SHIZUKU(
        label = "Shizuku (ADB Shell)",
        subtitle = "Force-stops WhatsApp, blocks background wakeups, plus standard shields"
    ),
    ROOT(
        label = "Root (su)",
        subtitle = "Full root force-stop, appops restriction & optional package suspension"
    )
}
