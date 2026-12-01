package com.mkx.hrttracker.data.backup

/**
 * The name a passkey provider or security key goes by, from its AAGUID: the
 * keyring keeps the AAGUID (encrypted, see [KeyringCrypto.slotAaguid]) and the
 * name is looked up when shown, so a newer table names older slots too.
 * Names are product names and stay untranslated.
 */
object AuthenticatorNames {
    /** Null for an unknown or all-zero AAGUID. */
    fun of(aaguid: String?): String? = aaguid?.lowercase()?.let { SOFTWARE[it] ?: HARDWARE[it] }

    /** The canonical lowercase form of a 16-byte AAGUID; null when it is all zeros or not 16 bytes. */
    fun format(aaguid: ByteArray?): String? {
        if (aaguid == null || aaguid.size != 16 || aaguid.all { it.toInt() == 0 }) return null
        val hex = aaguid.joinToString("") { "%02x".format(it) }
        return "${hex.substring(0, 8)}-${hex.substring(8, 12)}-${hex.substring(12, 16)}-${hex.substring(16, 20)}-${hex.substring(20)}"
    }

    // Software and platform providers: the names in aaguid.json (not
    // combined_aaguid.json, whose extra rows come from FIDO MDS3) of
    // https://github.com/passkeydeveloper/passkey-authenticator-aaguids at
    // commit cd4f847a6144acb2281e6b7bd98326e3bac3fdc7 (2026-11-15), icons left
    // out. The repository states no licence; it exists for naming passkeys in
    // management UIs, which is the only use here. See docs/third-party-notices.md.
    // Frozen: the list is deprecated and aaguid.json returns {} from 2027-01-06, so
    // don't refresh from a later commit; add a row by hand if one is missing.
    private val SOFTWARE = mapOf(
        "7c30bcef-f035-4e21-9175-5c985b4b239c" to "TeamPass",
        "6d6f6e69-6361-4d33-a001-706173736b79" to "Monica Pass",
        "a11a5faa-9f32-4b8c-8c5d-2f7d13e8c942" to "AliasVault",
        "ea9b8d66-4d01-1d21-3ce4-b6b48cb575d4" to "Google Password Manager",
        "adce0002-35bc-c60a-648b-0b25f1f05503" to "Chrome on Mac",
        "08987058-cadc-4b81-b6e1-30de50dcbe96" to "Windows Hello",
        "9ddd1817-af5a-4672-a2b9-3e3dd95000a9" to "Windows Hello",
        "6028b017-b1d4-4c02-b4b3-afcdafc96bb2" to "Windows Hello",
        "dd4ec289-e01d-41c9-bb89-70fa845d4bf2" to "iCloud Keychain (Managed)",
        "531126d6-e717-415c-9320-3d9aa6981239" to "Dashlane",
        "bada5566-a7aa-401f-bd96-45619a55120d" to "1Password",
        "b84e4048-15dc-4dd0-8640-f4f60813c8af" to "NordPass",
        "0ea242b4-43c4-4a1b-8b17-dd6d0b6baec6" to "Keeper",
        "891494da-2c90-4d31-a9cd-4eab0aed1309" to "Sésame",
        "f3809540-7f14-49c1-a8b3-8f813b225541" to "Enpass",
        "b5397666-4885-aa6b-cebf-e52262a439a2" to "Chromium Browser",
        "771b48fd-d3d4-4f74-9232-fc157ab0507a" to "Edge on Mac",
        "39a5647e-1853-446c-a1f6-a79bae9f5bc7" to "IDmelon",
        "d548826e-79b4-db40-a3d8-11116f7e8349" to "Bitwarden",
        "fbfc3007-154e-4ecc-8c0b-6e020557d7bd" to "Apple Passwords",
        "53414d53-554e-4700-0000-000000000000" to "Samsung Pass",
        "66a0ccb3-bd6a-191f-ee06-e375c50b9846" to "Thales Bio iOS SDK",
        "8836336a-f590-0921-301d-46427531eee6" to "Thales Bio Android SDK",
        "cd69adb5-3c7a-deb9-3177-6800ea6cb72a" to "Thales PIN Android SDK",
        "17290f1e-c212-34d0-1423-365d729f09d9" to "Thales PIN iOS SDK",
        "50726f74-6f6e-5061-7373-50726f746f6e" to "Proton Pass",
        "fdb141b2-5d84-443e-8a35-4698c205a502" to "KeePassXC",
        "eaecdef2-1c31-5634-8639-f1cbd9c00a08" to "KeePassDX",
        "9addb28c-b46f-4402-808f-019651441ff3" to "KeePassPasskey",
        "cc45f64e-52a2-451b-831a-4edd8022a202" to "ToothPic Passkey Provider",
        "bfc748bb-3429-4faa-b9f9-7cfa9f3b76d0" to "iPasswords",
        "b35a26b2-8f6e-4697-ab1d-d44db4da28c6" to "Zoho Vault",
        "b78a0a55-6ef8-d246-a042-ba0f6d55050c" to "LastPass",
        "de503f9c-21a4-4f76-b4b7-558eb55c6f89" to "Devolutions",
        "22248c4c-7a12-46e2-9a41-44291b373a4d" to "LogMeOnce",
        "a10c6dd9-465e-4226-8198-c7c44b91c555" to "Kaspersky Password Manager",
        "d350af52-0351-4ba2-acd3-dfeeadc3f764" to "pwSafe",
        "d3452668-01fd-4c12-926c-83a4204853aa" to "Microsoft Password Manager",
        "6d212b28-a2c1-4638-b375-5932070f62e9" to "initial",
        "d49b2120-b865-4191-8cea-be84a52b0485" to "Heimlane Vault",
        "93fea28e-9b08-41d0-b663-20c36b008e70" to "Share Credentials",
        "e8b7f4a2-c3d5-e6f7-890a-b1c2d3e4f567" to "Sherlocked",
        "d9be9d39-e6a6-4c28-a581-32b044d986e4" to "Sticky Password Manager",
        "70617373-7761-6c6c-6669-646f32303236" to "Passwall",
        "c9cadfc9-89a9-489e-a25a-c7e86a4d5f15" to "Burp Suite Navigation Recorder",
        "fa37f553-f9b6-4adb-ac53-8bbb57ebdf0d" to "Norton Password Manager",
        "a4a2d88e-9796-4356-9164-e2a5a8bd019c" to "Avast Password Manager",
        "e7db2bd3-f2fe-4d71-ad78-7e7aa166cfd1" to "Avira Password Manager",
        "6bb49926-160a-4306-a100-4eb39ba6ac45" to "AVG Password Manager",
        "da583154-ce16-4cdf-9fe6-1dba788c0998" to "Hey Be Safe",
        "d2717a32-9851-48a8-9961-b264c97a411a" to "Fenko Vault",
        "65c97700-f5ef-4d5c-8a42-f30e45ac94b7" to "Royal Vault",
        "5ca471bb-a56d-46ad-a496-67e70e9ed9fb" to "Parcel",
        "45e3057e-b2f9-48ed-912f-9b901e153b16" to "Uniqkey",
        "87f5ec51-f721-4feb-9fe4-be18c4971894" to "PassCard",
        "477b05cd-7f78-4fe7-b629-27247f296138" to "WALLIX Vault",
        "53e7a7a5-e75f-4d3d-9483-12fc779cdf23" to "Password Depot",
        "cb6f6666-38ea-4873-9161-ff456a82d316" to "iPass Secure Auth",
        "9c1f2b6e-4d3a-4f7c-8b21-5e6a7d8c9f01" to "Idira",
        "9f8a3b2c-1d4e-4f6a-8b0c-2e1d3c4b5a69" to "U2 Secured",
        "69840def-9dcf-4632-bf87-6ac2e451b4f5" to "Keyholm",
        "35d5ea15-ab24-4416-bdd1-f204c9bce1b6" to "CyberFOX Password Manager",
        "f1d0badc-0def-4f1d-8bad-c0def1d0badc" to "fidont",
        "c4ed941c-86d3-4532-a6a9-bc42b80d5c38" to "Authn8",
        "441f5bad-a8ec-4572-8094-ee73a1c7cec7" to "Fobb Security",
        "16a5a15d-7244-4563-856d-a5167d8b9783" to "Pleasant Password Server",
        "7c596f1a-3e42-4b8d-9a0f-5d2ce1b84493" to "Cyclop Passkey",
    )

    // Hardware keys: only common ones, by hand from the vendor's own page or
    // the AAGUID constant in the vendor's own firmware, never from FIDO MDS or
    // lists built from it, except Microsoft Learn's vendor table (CC BY 4.0),
    // used for Google Titan and Kensington VeriMark, which publish no AAGUID
    // themselves, and for the generic name of one Token2 row. Models
    // that share an AAGUID get the series name, as the AAGUID can't tell them
    // apart. FIPS, CSPN, CCN and enterprise-profile keys are left out. Identiv
    // and Solo 2 have no row; Ledger's Apex P build is left out as the source
    // gives no product name.
    private val HARDWARE = mapOf(
        // Yubico, "YubiKey hardware FIDO2 AAGUIDs" (support.yubico.com/s/article/
        // YubiKey-hardware-FIDO2-AAGUIDs, read 2026-12-01).
        // YubiKey 5, 5C, 5 Nano, 5C Nano: firmware 5.1; 5.2 and 5.4; 5.7 (two); 5.8.
        "cb69481e-8ff7-4039-93ec-0a2729a154a8" to "YubiKey 5 Series",
        "ee882879-721c-4913-9775-3dfcce97072a" to "YubiKey 5 Series",
        "19083c3d-8383-4b18-bc03-8f1c9ab2fd1b" to "YubiKey 5 Series",
        "ff4dac45-ede8-4ec2-aced-cf66103f4335" to "YubiKey 5 Series",
        "0a357157-9b18-4c8a-920e-d156e972b2f8" to "YubiKey 5 Series",
        // YubiKey 5 NFC: firmware 5.1.
        "fa2b99dc-9e39-4257-8f92-4a30d23c4118" to "YubiKey 5 NFC",
        // YubiKey 5 NFC and 5C NFC: firmware 5.2 and 5.4; 5.7 (two); 5.8.
        "2fc0579f-8113-47ea-b116-bb5a8db9202a" to "YubiKey 5 Series with NFC",
        "a25342c0-3cdc-4414-8e46-f4807fca511c" to "YubiKey 5 Series with NFC",
        "d7781e5d-e353-46aa-afe2-3ca49f13332a" to "YubiKey 5 Series with NFC",
        "f4ce5fc0-57d3-46f5-a736-efb7d5bc63b5" to "YubiKey 5 Series with NFC",
        // YubiKey 5 NFC and 5C NFC - Enhanced PIN: firmware 5.7; 5.8.
        "662ef48a-95e2-4aaa-a6c1-5b9c40375824" to "YubiKey 5 Series with NFC - Enhanced PIN",
        "0ebd9f2c-f685-441c-8c3e-a02a234a840a" to "YubiKey 5 Series with NFC - Enhanced PIN",
        // YubiKey 5Ci: firmware 5.2 and 5.4; 5.7 (two); 5.8.
        "c5ef55ff-ad9a-4b9f-b580-adebafe026d0" to "YubiKey 5Ci",
        "a02167b9-ae71-4ac7-9a07-06432ebb6f1c" to "YubiKey 5Ci",
        "24673149-6c86-42e7-98d9-433fb5b73296" to "YubiKey 5Ci",
        "03012cb7-4fb2-42e7-9e8d-a81f10e2a5e9" to "YubiKey 5Ci",
        // YubiKey Bio - FIDO Edition: firmware 5.5 and 5.6; 5.7 (two); 5.8.
        "d8522d9f-575b-4866-88a9-ba99fa02f35b" to "YubiKey Bio",
        "dd86a2da-86a0-4cbe-b462-4bd31f57bc6f" to "YubiKey Bio",
        "7409272d-1ff9-4e10-9fc9-ac0019c124fd" to "YubiKey Bio",
        "9dd8d593-2213-438a-97f8-d6b813d51c27" to "YubiKey Bio",
        // YubiKey Bio - Multi-protocol Edition: firmware 5.6; 5.7 (two); 5.8.
        "7d1351a6-e097-4852-b8bf-c9ac5c9ce4a3" to "YubiKey Bio",
        "90636e1f-ef82-43bf-bdcf-5255f139d12f" to "YubiKey Bio",
        "34744913-4f57-4e6e-a527-e9ec3c4b94e6" to "YubiKey Bio",
        "ba0a9266-40d8-4048-9786-d710b5474752" to "YubiKey Bio",
        // Security Key by Yubico (blue, USB-A only): firmware 5.1; 5.2.
        "f8a011f3-8c0a-4d15-8006-17111f9edc7d" to "Security Key by Yubico",
        "b92c3f9a-c014-4056-887f-140a2501163b" to "Security Key by Yubico",
        // Security Key NFC by Yubico: blue 5.1, blue 5.2 and 5.4; black 5.4, 5.7 (two), 5.8.
        "6d44ba9b-f6ec-2e49-b930-0c8fe920cb73" to "Security Key NFC by Yubico",
        "149a2021-8ef6-4133-96b8-81f8d5b7f1f5" to "Security Key NFC by Yubico",
        "a4e9fc6d-4cbe-4758-b8ba-37598bb5bbaa" to "Security Key NFC by Yubico",
        "e77e3c64-05e3-428b-8824-0cbeb04b829d" to "Security Key NFC by Yubico",
        "b7d3f68e-88a6-471e-9ecf-2df26d041ede" to "Security Key NFC by Yubico",
        "0f083f18-4105-43a8-ad69-24e812e38141" to "Security Key NFC by Yubico",
        // Feitian, "FEITIAN FIDO Security Key" table (fido.ftsafe.com/products/, read 2026-12-01).
        // ePass FIDO A4B/K39 and ePass FIDO Plus K28E (CTAP 2.1); ePassFIDO K10, A4B, K28 (CTAP 2.0);
        // ePassFIDO K39, ePassFIDO NFC and ePassFIDO NFC Plus K9/K40 (CTAP 2.0).
        "12755c32-8ad1-46eb-881c-e0b38d848b09" to "Feitian ePass FIDO",
        "833b721a-ff5f-4d00-bb2e-bdda3ec01e29" to "Feitian ePass FIDO",
        "ee041bce-25e5-4cdb-8f86-897fd6418464" to "Feitian ePass FIDO",
        "234cd403-35a2-4cc2-8015-77ea280c77f5" to "Feitian ePass FIDO NFC",
        "78ba3993-d784-4f44-8d6e-cc0a8ad5230e" to "Feitian ePass FIDO NFC Plus",
        "310b2830-bd4a-4da5-832e-9a0dfc90abf2" to "Feitian MultiPass FIDO",
        "77010bd7-212a-4fc9-b236-d2ca5e9d4084" to "Feitian BioPass FIDO",
        "b6ede29c-3772-412c-8a78-539c1f4c62d2" to "Feitian BioPass FIDO Plus",
        "4c0cf95d-2f40-43b5-ba42-4c83a11c04ba" to "Feitian BioPass FIDO Pro",
        "12ded745-4bed-47d4-abaa-e713f51d6393" to "Feitian AllinPass FIDO",
        "3e22415d-7fdf-4ea4-8a0c-dd60c4249b9d" to "Feitian iePass FIDO",
        "2c0df832-92de-4be1-8412-88a8f074df4a" to "Feitian FIDO Java Card",
        "8c97a730-3f7b-41a6-87d6-1e9b62bda6f0" to "Feitian FIDO Fingerprint Card",
        // Token2, the AAGUID line of each product page (token2.com/products/..., read 2026-12-01).
        // PIN+ Release3.4, Mini-A/Mini-C R3.4, Dual Ace R3.4, Bio3 R3.4, Release3.3 TypeC, NFC cards.
        "eabb46cc-e241-80bf-ae9e-96fa6d2975cf" to "Token2 PIN+ Series",
        // ab32f0c6: listed on the KeyTen (T2-76) page; named generically, as Microsoft Learn (below)
        // does, since other Token2 models may report it.
        "ab32f0c6-2239-afbb-c470-d2ef4e254db7" to "Token2 FIDO2 Security Key",
        // Thetis, the AAGUID line of each product page (thetis.io/products/..., read 2026-12-01).
        "965bf694-423d-dc06-13d0-bb6c8402a5ea" to "Thetis FIDO2 Security Key",
        "6002f033-3c07-ce3e-d0f7-0ffe5ed42543" to "Thetis BioFP",
        "0d9b2e56-566b-c393-2940-f821b7f15d6d" to "Thetis BLE",
        // PRO (PinPlex), PRO-A, PRO-C, Nano-A, Nano-C; then PRO L2, PRO-C Plus L2 and BioFP Plus.
        "a3975549-b191-fd67-b8fb-017e2917fdb3" to "Thetis PRO or Nano",
        "1f8e43df-71ff-e11d-bea3-c4ee7003b232" to "Thetis PRO L2 or BioFP Plus",
        // "FIDO2 Security Key - Passkey, USB-A & USB Type C Adapter" page.
        "cdbdaea2-c415-5073-50f7-c04e968640b6" to "Thetis FIDO2 Security Key",
        // Nitrokey, docs/identifiers.md "FIDO2 AAGUID" in Nitrokey/nitrokey-3-firmware
        // @ d0de7abbfa6822290d246c116d19b5082a1a44f2: 3 xN (lpc55), 3 AM (nrf52), Passkey.
        "ec99db19-cd1f-4c06-a2a9-940f17a6a30b" to "Nitrokey 3",
        "2cd2f727-f6ca-44da-8f48-5c2e5da000a2" to "Nitrokey 3",
        "9a03e537-4cbe-4a01-b2e2-242e0dd9a59b" to "Nitrokey Passkey",
        // Nitrokey FIDO2: global_aaguid in targets/stm32l432/src/attestation.c of
        // Nitrokey/nitrokey-fido2-firmware @ 12f2c14c6d7752293385c4c2f5317f16b0b63e61.
        "c39efba6-fcf4-4c3e-828b-fc4a6115a0ff" to "Nitrokey FIDO2",
        // SoloKeys Solo 1: metadata/Solo-, SoloTap- and Somu-FIDO2-CTAP2-Authenticator.json
        // of solokeys/solo1 @ fc8d2867c5ba8161302b809c80fa1fd6a4df94a2.
        "8876631b-d4a0-427f-5773-0ec71c9e0279" to "SoloKeys Solo",
        "8976631b-d4a0-427f-5773-0ec71c9e0279" to "SoloKeys Solo Tap",
        "9876631b-d4a0-427f-5773-0ec71c9e0279" to "SoloKeys Somu",
        // OnlyKey: CTAP_AAGUID and CERTIFIED_CTAP_AAGUID in fido2/ctap.h of
        // trustcrypto/libraries @ 44f6ef46e6b0cb722b7d158429c0daf6cce2a52d.
        "79d699df-0191-4b10-b903-5467e7ce8231" to "OnlyKey",
        "998f358b-2dd2-4cbe-a43a-e8107438dfb3" to "OnlyKey",
        // Trezor: _AAGUID in core/src/apps/webauthn/fido2.py (also core/src/apps/webauthn/
        // README.md) of trezor/trezor-firmware @ 3efbd915a514c329a51ce24dfab86d5a4442ba06;
        // one constant for every model running the core firmware.
        "d6d0bdc3-62ee-c4db-de8d-7a656e4a4487" to "Trezor",
        // Ledger Security Key app: AAGUID per device in src/ctap2/aaguid.c of
        // LedgerHQ/app-security-key @ 1fce46957b5d155cc2d5d47d2cea6840e50b3b23.
        "fcb1bcb4-f370-078c-6993-bc24d0ae3fbe" to "Ledger Nano X",
        "58b44d0b-0a7c-f33a-fd48-f7153c871352" to "Ledger Nano S Plus",
        "6e24d385-004a-16a0-7bfe-efd963845b34" to "Ledger Stax",
        "1d8cac46-47a1-3386-af50-e88ae46fe802" to "Ledger Flex",
        // GoTrust, "Idem Key Technical Manual" (resource.gotrustid.com/idemkey/manual/
        // GoTrust_IdemKey_technical_manual.pdf, rev. 30/5/2022, read 2026-12-01): Key-A, Key-C.
        "3b1adb99-0dfe-46fd-90b8-7f7614a4de2a" to "GoTrust Idem Key",
        "e6fbe60b-b3b2-4a07-8e81-5b47e5f15e30" to "GoTrust Idem Key",
        // Swissbit, security advisory SB-2025-01 (swissbit.com/en/support/security-advisories/
        // sb-2025-01, read 2026-12-01): iShield Key 1 series (iShield Key Pro, iShield Key FIDO2).
        "931327dd-c89b-406c-a81e-ed7058ef36c6" to "Swissbit iShield Key",
        "5d629218-d3a5-11ed-afa1-0242ac120002" to "Swissbit iShield Key",
        // HID, "AAGUID for Crescendo Devices" (docs.hidglobal.com/crescendo/htog/aaguid.htm,
        // read 2026-12-01): the USB keys only; cards, licences, FIPS and Enterprise Edition left out.
        "692db549-7ae5-44d5-a1e5-dd20a493b723" to "HID Crescendo Key",
        "7991798a-a7f3-487f-98c0-3faf7a458a04" to "HID Crescendo Key V3",
        "87c13177-85d6-40ac-8c61-fe7ab3de9dfb" to "HID Crescendo Key V3",
        // Microsoft Learn, "Microsoft Entra ID attestation for FIDO2 security key vendors"
        // (learn.microsoft.com/en-us/entra/identity/authentication/concept-fido2-hardware-vendor,
        // updated 2026-11-18, read 2026-12-01; CC BY 4.0).
        "42b4fb4a-2866-43b2-9bf7-6c6669c2e5d3" to "Google Titan Security Key v2",
        "d94a29d9-52dd-4247-9c2d-8b818b610389" to "Kensington VeriMark Guard Fingerprint Key",
        "09619fbf-d75e-4a62-be1d-fe4d240864ae" to "Kensington VeriMark Guard 2.1 Fingerprint Key",
        "76692dc1-c56a-48d9-8e7d-31b5ced430ac" to "Kensington VeriMark NFC+ USB-A Security Key",
        "ee7fa1e0-9539-432f-bd43-9c2fc6d4f311" to "Kensington VeriMark NFC+ USB-C Security Key",
    )
}
