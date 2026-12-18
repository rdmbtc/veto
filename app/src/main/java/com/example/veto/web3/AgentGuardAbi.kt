package com.example.veto.web3

import com.example.veto.model.AgentRules
import com.example.veto.web3.Keccak256.toHex
import java.math.BigInteger

/**
 * Pure-Kotlin Solidity ABI calldata encoder & return decoder for `contracts/AgentGuard.sol`
 * and ERC-20 `USDC`. Mirrors `web3/android-kotlin/data/GuardContract.kt` without heavy runtime deps.
 */
object AgentGuardAbi {

    // ---- Write calldata (signed via Circle OwnerSigner or Guardian) ------------------------

    fun approveRequest(id: Long): String =
        encode("approveRequest(uint256)", padUint256(id))

    fun vetoRequest(id: Long): String =
        encode("vetoRequest(uint256)", padUint256(id))

    fun freezeAll(): String = Keccak256.selector("freezeAll()")

    fun unfreezeAll(): String = Keccak256.selector("unfreezeAll()")

    fun deposit(amount: Usdc): String =
        encode("deposit(uint256)", padUint256(amount.toBigInteger()))

    fun erc20Approve(spender: String, amount: Usdc): String =
        encode("approve(address,uint256)", padAddress(spender), padUint256(amount.toBigInteger()))

    fun erc20Transfer(to: String, amount: Usdc): String =
        encode("transfer(address,uint256)", padAddress(to), padUint256(amount.toBigInteger()))

    fun withdraw(to: String, amount: Usdc): String =
        encode("withdraw(address,uint256)", padAddress(to), padUint256(amount.toBigInteger()))

    fun registerAgent(agent: String, name: String, rules: AgentRules): String {
        val nameBytes = name.toByteArray(Charsets.UTF_8)
        val paddedNameHex = buildString {
            append(padUint256(nameBytes.size.toLong()))
            if (nameBytes.isNotEmpty()) {
                val hex = nameBytes.toHex()
                val padLen = ((nameBytes.size + 31) / 32) * 64
                append(hex.padEnd(padLen, '0'))
            }
        }
        // Head has 6 static 32-byte words (address + string offset + 4 uint256 struct fields) = 192 bytes (0xc0)
        return encode(
            "registerAgent(address,string,(uint256,uint256,uint256,uint256))",
            padAddress(agent),
            padUint256(192L),
            padUint256(rules.dailyBudget.toBigInteger()),
            padUint256(rules.perTxCap.toBigInteger()),
            padUint256(rules.autoApproveBelow.toBigInteger()),
            padUint256(rules.maxPaymentsPerMinute.toLong()),
            paddedNameHex,
        )
    }

    fun removeAgent(agent: String): String =
        encode("removeAgent(address)", padAddress(agent))

    fun setGuardian(newGuardian: String): String =
        encode("setGuardian(address)", padAddress(newGuardian))

    fun setAgentEnabled(agent: String, enabled: Boolean): String =
        encode("setAgentEnabled(address,bool)", padAddress(agent), padBool(enabled))

    fun setAgentRules(agent: String, rules: AgentRules): String =
        encode(
            "setAgentRules(address,(uint256,uint256,uint256,uint256))",
            padAddress(agent),
            padUint256(rules.dailyBudget.toBigInteger()),
            padUint256(rules.perTxCap.toBigInteger()),
            padUint256(rules.autoApproveBelow.toBigInteger()),
            padUint256(rules.maxPaymentsPerMinute.toLong()),
        )

    fun setWhitelistEnforced(enforced: Boolean): String =
        encode("setWhitelistEnforced(bool)", padBool(enforced))

    fun setDomainAllowed(domainHash: ByteArray, allowed: Boolean): String =
        encode("setDomainAllowed(bytes32,bool)", padBytes32(domainHash), padBool(allowed))

    fun setDomainRecipient(domainHash: ByteArray, payTo: String): String =
        encode("setDomainRecipient(bytes32,address)", padBytes32(domainHash), padAddress(payTo))

    fun pay(domainHash: ByteArray, amount: Usdc, ref: ByteArray): String =
        encode(
            "pay(bytes32,uint256,bytes32)",
            padBytes32(domainHash),
            padUint256(amount.toBigInteger()),
            padBytes32(ref),
        )

    // ---- Read-only eth_call calldata -------------------------------------------------------

    fun vaultBalanceCall(): String = Keccak256.selector("vaultBalance()")

    fun frozenCall(): String = Keccak256.selector("frozen()")

    fun whitelistEnforcedCall(): String = Keccak256.selector("whitelistEnforced()")

    fun ownerCall(): String = Keccak256.selector("owner()")

    fun guardianCall(): String = Keccak256.selector("guardian()")

    fun usdcCall(): String = Keccak256.selector("usdc()")

    fun isDomainAllowedCall(domainHash: ByteArray): String =
        encode("isDomainAllowed(bytes32)", padBytes32(domainHash))

    fun remainingTodayCall(agent: String): String =
        encode("remainingToday(address)", padAddress(agent))

    fun erc20BalanceOfCall(address: String): String =
        encode("balanceOf(address)", padAddress(address))

    fun erc20AllowanceCall(owner: String, spender: String): String =
        encode("allowance(address,address)", padAddress(owner), padAddress(spender))

    // ---- Decoders --------------------------------------------------------------------------

    fun decodeUint256(hexResult: String): BigInteger {
        val clean = hexResult.removePrefix("0x").trim()
        if (clean.isEmpty()) return BigInteger.ZERO
        val word = if (clean.length > 64) clean.take(64) else clean
        return runCatching { BigInteger(word, 16) }.getOrDefault(BigInteger.ZERO)
    }

    fun decodeBool(hexResult: String): Boolean = decodeUint256(hexResult) != BigInteger.ZERO

    fun decodeAddress(hexResult: String): String {
        val clean = hexResult.removePrefix("0x").trim().lowercase()
        if (clean.length < 40) return "0x" + clean.padStart(40, '0')
        val word = if (clean.length > 64) clean.take(64) else clean
        return "0x" + word.takeLast(40)
    }

    // ---- Helpers ---------------------------------------------------------------------------

    private fun encode(signature: String, vararg words: String): String =
        buildString {
            append(Keccak256.selector(signature))
            for (word in words) append(word)
        }

    private fun padAddress(address: String): String {
        val clean = address.trim().removePrefix("0x").lowercase()
        require(clean.length == 40 && clean.all { it in '0'..'9' || it in 'a'..'f' }) {
            "Invalid EVM address: $address"
        }
        return clean.padStart(64, '0')
    }

    private fun padUint256(value: Long): String = padUint256(BigInteger.valueOf(value.coerceAtLeast(0L)))

    private fun padUint256(value: BigInteger): String {
        require(value >= BigInteger.ZERO) { "uint256 must be non-negative" }
        return value.toString(16).padStart(64, '0')
    }

    private fun padBool(value: Boolean): String =
        (if (value) "1" else "0").padStart(64, '0')

    private fun padBytes32(bytes: ByteArray): String {
        require(bytes.size == 32) { "bytes32 requires exactly 32 bytes, got ${bytes.size}" }
        return bytes.toHex()
    }
}
