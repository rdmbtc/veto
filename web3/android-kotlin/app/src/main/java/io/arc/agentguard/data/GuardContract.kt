package io.arc.agentguard.data

import io.arc.agentguard.core.ArcConfig
import io.arc.agentguard.core.Usdc
import io.arc.agentguard.domain.AgentRules
import org.web3j.abi.FunctionEncoder
import org.web3j.abi.FunctionReturnDecoder
import org.web3j.abi.TypeReference
import org.web3j.abi.datatypes.Address
import org.web3j.abi.datatypes.Bool
import org.web3j.abi.datatypes.DynamicArray
import org.web3j.abi.datatypes.DynamicStruct
import org.web3j.abi.datatypes.Function
import org.web3j.abi.datatypes.StaticStruct
import org.web3j.abi.datatypes.Type
import org.web3j.abi.datatypes.Utf8String
import org.web3j.abi.datatypes.generated.Bytes32
import org.web3j.abi.datatypes.generated.Uint256
import org.web3j.protocol.Web3j
import org.web3j.protocol.core.DefaultBlockParameterName
import org.web3j.protocol.core.methods.request.Transaction
import org.web3j.protocol.http.HttpService
import java.math.BigInteger

/** ABI structs of AgentGuard.sol. */
class RulesStruct(daily: Uint256, perTx: Uint256, autoBelow: Uint256, perMin: Uint256) :
    StaticStruct(daily, perTx, autoBelow, perMin)

class AgentStruct(
    enabled: Bool, name: Utf8String,
    dailyBudget: Uint256, perTxCap: Uint256, autoApproveBelow: Uint256, maxPerMinute: Uint256,
    spentToday: Uint256, dayStart: Uint256, windowStart: Uint256, windowCount: Uint256,
    totalSpent: Uint256, totalCalls: Uint256,
) : DynamicStruct(
    enabled, name, dailyBudget, perTxCap, autoApproveBelow, maxPerMinute,
    spentToday, dayStart, windowStart, windowCount, totalSpent, totalCalls,
)

class RequestStruct(
    id: Uint256, agent: Address, domainHash: Bytes32, amount: Uint256, ref: Bytes32,
    createdAt: Uint256, expiresAt: Uint256, status: Uint256,
) : StaticStruct(id, agent, domainHash, amount, ref, createdAt, expiresAt, status)

/** Raw calldata for every write the app can make. Sign + send through [OwnerSigner]. */
object GuardCalls {
    private fun enc(name: String, vararg inputs: Type<*>): String =
        FunctionEncoder.encode(Function(name, inputs.toList(), emptyList()))

    private fun u(v: Long) = Uint256(BigInteger.valueOf(v))

    private fun rules(r: AgentRules) = RulesStruct(
        Uint256(r.dailyBudget.toBigInteger()), Uint256(r.perTxCap.toBigInteger()),
        Uint256(r.autoApproveBelow.toBigInteger()), u(r.maxPaymentsPerMinute.toLong()),
    )

    // Owner (needs biometric + owner wallet PIN challenge)
    fun approve(id: Long) = enc("approveRequest", u(id))
    fun veto(id: Long) = enc("vetoRequest", u(id))
    fun unfreeze() = enc("unfreezeAll")
    fun deposit(amount: Usdc) = enc("deposit", Uint256(amount.toBigInteger()))
    fun setEnabled(agent: String, on: Boolean) = enc("setAgentEnabled", Address(agent), Bool(on))
    fun setRules(agent: String, r: AgentRules) = enc("setAgentRules", Address(agent), rules(r))
    fun register(agent: String, name: String, r: AgentRules) =
        enc("registerAgent", Address(agent), Utf8String(name), rules(r))
    fun setWhitelistEnforced(on: Boolean) = enc("setWhitelistEnforced", Bool(on))
    fun setDomainAllowed(hash: ByteArray, allowed: Boolean) =
        enc("setDomainAllowed", Bytes32(hash), Bool(allowed))
    fun setDomainRecipient(hash: ByteArray, payTo: String) =
        enc("setDomainRecipient", Bytes32(hash), Address(payTo))

    // Guardian (a dedicated key stored on the phone, may ONLY freeze) — the KILL SWITCH
    fun freezeAll() = enc("freezeAll")

    // Agent side (sent from the agent's Circle wallet by your agent runtime / backend)
    fun pay(domainHash: ByteArray, amount: Usdc, ref: ByteArray) =
        enc("pay", Bytes32(domainHash), Uint256(amount.toBigInteger()), Bytes32(ref))
}

/** Read-only eth_call wrapper. */
class GuardReader(
    private val web3: Web3j = Web3j.build(HttpService(ArcConfig.RPC_URL)),
    private val guard: String = ArcConfig.AGENT_GUARD_ADDRESS,
) {
    private fun call(to: String, fn: Function): List<Type<*>> {
        val out = web3.ethCall(
            Transaction.createEthCallTransaction(null, to, FunctionEncoder.encode(fn)),
            DefaultBlockParameterName.LATEST,
        ).send().value ?: return emptyList()
        return FunctionReturnDecoder.decode(out, fn.outputParameters)
    }

    fun vaultBalance(): Usdc {
        val r = call(guard, Function("vaultBalance", emptyList(), listOf(object : TypeReference<Uint256>() {})))
        return Usdc.from((r[0] as Uint256).value)
    }

    fun isFrozen(): Boolean {
        val r = call(guard, Function("frozen", emptyList(), listOf(object : TypeReference<Bool>() {})))
        return (r[0] as Bool).value
    }

    fun agentAddresses(limit: Long = 50): List<String> {
        val r = call(
            guard,
            Function(
                "getAgents", listOf(u0(), Uint256(limit)),
                listOf(object : TypeReference<DynamicArray<Address>>() {}),
            ),
        )
        @Suppress("UNCHECKED_CAST")
        return (r[0] as DynamicArray<Address>).value.map { it.value }
    }

    fun agent(address: String): Pair<AgentStruct, Usdc> {
        val r = call(
            guard,
            Function(
                "getAgent", listOf(Address(address)),
                listOf(object : TypeReference<AgentStruct>() {}, object : TypeReference<Uint256>() {}),
            ),
        )
        return (r[0] as AgentStruct) to Usdc.from((r[1] as Uint256).value)
    }

    fun pendingRequestIds(limit: Long = 20): List<Long> {
        val r = call(
            guard,
            Function(
                "getPendingRequests", listOf(u0(), Uint256(limit)),
                listOf(object : TypeReference<DynamicArray<Uint256>>() {}),
            ),
        )
        @Suppress("UNCHECKED_CAST")
        return (r[0] as DynamicArray<Uint256>).value.map { it.value.toLong() }
    }

    fun request(id: Long): RequestStruct {
        val r = call(
            guard,
            Function("getPendingRequest", listOf(Uint256(id)), listOf(object : TypeReference<RequestStruct>() {})),
        )
        return r[0] as RequestStruct
    }

    /** ERC-20 view of USDC for any wallet (agent wallets, the owner wallet). Never read native balance. */
    fun usdcBalanceOf(address: String): Usdc {
        val r = call(
            ArcConfig.USDC_ADDRESS,
            Function("balanceOf", listOf(Address(address)), listOf(object : TypeReference<Uint256>() {})),
        )
        return Usdc.from((r[0] as Uint256).value)
    }

    fun blockNumber(): Long = web3.ethBlockNumber().send().blockNumber.toLong()

    private fun u0() = Uint256(BigInteger.ZERO)
}
