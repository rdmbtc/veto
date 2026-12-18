// SPDX-License-Identifier: MIT
pragma solidity ^0.8.20;

import {Ownable} from "@openzeppelin/contracts/access/Ownable.sol";
import {ReentrancyGuard} from "@openzeppelin/contracts/utils/ReentrancyGuard.sol";
import {IERC20} from "@openzeppelin/contracts/token/ERC20/IERC20.sol";
import {SafeERC20} from "@openzeppelin/contracts/token/ERC20/utils/SafeERC20.sol";

/// @title AgentGuard
/// @notice Owner-controlled USDC vault for AI-agent x402 API payments.
/// @dev Sub-cent Nanopayments (Circle Gateway x402 batched, offchain) are metered
/// by the app; only high-value or approval-gated payments settle here. All amounts
/// are 6-decimal USDC units, never native value. Configure only a trusted USDC token.
contract AgentGuard is Ownable, ReentrancyGuard {
    using SafeERC20 for IERC20;

    struct AgentRules {
        uint256 dailyBudget;
        uint256 perTxCap;
        uint256 autoApproveBelow;
        uint256 maxPaymentsPerMinute;
    }

    struct Agent {
        bool enabled;
        string name;
        uint256 dailyBudget;
        uint256 perTxCap;
        uint256 autoApproveBelow;
        uint256 maxPaymentsPerMinute;
        uint256 spentToday;
        uint256 dayStart;
        // Raw rolling-buffer metadata: oldest retained timestamp and retained count.
        // Retained entries can be older than 60 seconds until overwritten.
        uint256 windowStart;
        uint256 windowCount;
        uint256 totalSpent;
        uint256 totalCalls;
    }

    struct PaymentWindow {
        uint256[100] timestamps;
        uint256 head;
    }

    enum RequestStatus { None, Pending, Approved, Vetoed, Cancelled, Expired }

    struct PendingRequest {
        uint256 id;
        address agent;
        bytes32 domainHash;
        uint256 amount;
        bytes32 ref;
        uint256 createdAt;
        uint256 expiresAt;
        RequestStatus status;
    }

    error ZeroAddress();
    error ZeroAmount();
    error InvalidRules();
    error AgentAlreadyRegistered();
    error UnknownAgent();
    error AgentDisabled();
    error VaultFrozen();
    error UnauthorizedGuardian();
    error DomainNotAllowed();
    error MissingRecipient();
    error TooManyDomains();
    error DailyBudgetExceeded();
    error AboveHardCap();
    error InsufficientBalance();
    error RequestNotPending();
    error RequestExpired();
    error RequestNotExpired();
    error NotRequestAgent();
    error StaleRequest();
    error OwnershipRenunciationDisabled();
    error MaxPaymentsPerMinuteExceeded();

    event Deposited(address indexed from, uint256 amount);
    event Withdrawn(address indexed to, uint256 amount);
    event AgentRegistered(address indexed agent, string name, AgentRules rules);
    event AgentEnabled(address indexed agent, bool enabled);
    event AgentRemoved(address indexed agent);
    event AgentRulesUpdated(address indexed agent, AgentRules rules);
    event DomainAllowed(bytes32 indexed domainHash, bool allowed);
    event DomainRecipientUpdated(bytes32 indexed domainHash, address indexed payTo);
    event WhitelistEnforced(bool enforced);
    event GuardianUpdated(address indexed guardian);
    event Frozen(bool by);
    event VelocityBrakeTripped(address indexed agent);
    event ApprovalRequested(uint256 indexed id, address indexed agent, bytes32 indexed domainHash, uint256 amount, bytes32 ref);
    event PaymentExecuted(address indexed agent, bytes32 indexed domainHash, address indexed recipient, uint256 amount, bytes32 ref);
    event RequestApproved(uint256 indexed id);
    event RequestVetoed(uint256 indexed id);
    event RequestCancelled(uint256 indexed id);
    event RequestExpiredEvent(uint256 indexed id);

    IERC20 public immutable usdc;
    bool public frozen;
    bool public whitelistEnforced = true;
    address public guardian;
    uint256 public nextRequestId = 1;
    mapping(bytes32 => address) public domainRecipient;
    mapping(bytes32 => bool) private _domainAllowed;
    mapping(address => Agent) private _agents;
    mapping(address => uint256) private _agentIndex;
    address[] private _agentList;
    mapping(uint256 => PendingRequest) private _requests;
    uint256[] private _pendingIds;
    mapping(uint256 => uint256) private _pendingIndex;
    // Registration generations prevent old requests from reviving after removal.
    mapping(address => uint256) private _generation;
    mapping(uint256 => uint256) private _requestGeneration;
    mapping(address => PaymentWindow) private _paymentWindows;

    constructor(address initialOwner, address usdc_) Ownable(initialOwner) {
        if (usdc_ == address(0)) revert ZeroAddress();
        usdc = IERC20(usdc_);
    }

    function renounceOwnership() public pure override {
        revert OwnershipRenunciationDisabled();
    }

    /// @notice Deposit owner-approved USDC; direct token transfers also fund the vault.
    function deposit(uint256 amount) external onlyOwner nonReentrant {
        if (amount == 0) revert ZeroAmount();
        usdc.safeTransferFrom(msg.sender, address(this), amount);
        emit Deposited(msg.sender, amount);
    }

    /// @notice Withdrawals remain available while frozen.
    function withdraw(address to, uint256 amount) external onlyOwner nonReentrant {
        if (to == address(0)) revert ZeroAddress();
        if (amount == 0) revert ZeroAmount();
        if (amount > vaultBalance()) revert InsufficientBalance();
        usdc.safeTransfer(to, amount);
        emit Withdrawn(to, amount);
    }

    /// @notice Register a new enabled agent with validated rules.
    function registerAgent(address agent, string calldata name, AgentRules calldata rules) external onlyOwner {
        if (agent == address(0)) revert ZeroAddress();
        if (_agentIndex[agent] != 0) revert AgentAlreadyRegistered();
        _validateRules(rules);
        Agent storage a = _agents[agent];
        a.enabled = true;
        a.name = name;
        a.dayStart = block.timestamp;
        a.windowStart = 0;
        a.windowCount = 0;
        _paymentWindows[agent].head = 0;
        _setRules(a, rules);
        _agentList.push(agent);
        _agentIndex[agent] = _agentList.length;
        ++_generation[agent];
        emit AgentRegistered(agent, name, rules);
    }

    function setAgentEnabled(address agent, bool enabled) external onlyOwner {
        _registered(agent).enabled = enabled;
        emit AgentEnabled(agent, enabled);
    }

    /// @notice Remove registration; existing requests remain cancellable but cannot be approved.
    function removeAgent(address agent) external onlyOwner {
        _registered(agent);
        uint256 index = _agentIndex[agent] - 1;
        address last = _agentList[_agentList.length - 1];
        _agentList[index] = last;
        _agentIndex[last] = index + 1;
        _agentList.pop();
        delete _agentIndex[agent];
        delete _agents[agent];
        _paymentWindows[agent].head = 0;
        emit AgentRemoved(agent);
    }

    function setAgentRules(address agent, AgentRules calldata rules) external onlyOwner {
        Agent storage a = _registered(agent);
        _validateRules(rules);
        if (a.maxPaymentsPerMinute != rules.maxPaymentsPerMinute) {
            a.windowStart = 0;
            a.windowCount = 0;
            _paymentWindows[agent].head = 0;
        }
        _setRules(a, rules);
        emit AgentRulesUpdated(agent, rules);
    }

    /// @notice Hash the exact hostname with keccak256(bytes(hostname)); no normalization occurs.
    function setDomainAllowed(bytes32 domainHash, bool allowed) external onlyOwner {
        _setDomainAllowed(domainHash, allowed);
    }

    function setDomainsAllowed(bytes32[] calldata hashes, bool allowed) external onlyOwner {
        if (hashes.length > 50) revert TooManyDomains();
        for (uint256 i; i < hashes.length; ++i) _setDomainAllowed(hashes[i], allowed);
    }

    /// @notice Pending approvals use the current vetted recipient, not a captured address.
    function setDomainRecipient(bytes32 domainHash, address payTo) external onlyOwner {
        if (payTo == address(0)) revert ZeroAddress();
        domainRecipient[domainHash] = payTo;
        emit DomainRecipientUpdated(domainHash, payTo);
    }

    function setWhitelistEnforced(bool enforced) external onlyOwner {
        whitelistEnforced = enforced;
        emit WhitelistEnforced(enforced);
    }

    function setGuardian(address newGuardian) external onlyOwner {
        if (newGuardian == address(0)) revert ZeroAddress();
        guardian = newGuardian;
        emit GuardianUpdated(newGuardian);
    }

    /// @notice Owner or guardian can freeze at any time, including while already frozen.
    function freezeAll() external {
        if (msg.sender != owner() && msg.sender != guardian) revert UnauthorizedGuardian();
        frozen = true;
        emit Frozen(true);
    }

    function unfreezeAll() external onlyOwner {
        frozen = false;
        emit Frozen(false);
    }

    /// @notice Execute an automatic payment or create a one-hour owner-approval request.
    /// @dev The hard cap applies to every new request/payment. Accepted pay calls (including
    /// queued requests) consume velocity; owner approvals do not consume velocity again.
    /// Returns (false, 0) on a persistent auto-disable, (true, 0) on immediate execution.
    function pay(bytes32 domainHash, uint256 amount, bytes32 ref)
        external nonReentrant returns (bool executed, uint256 requestId)
    {
        if (frozen) revert VaultFrozen();
        Agent storage a = _registered(msg.sender);
        if (!a.enabled) revert AgentDisabled();
        if (amount == 0) revert ZeroAmount();
        if (whitelistEnforced && !_domainAllowed[domainHash]) revert DomainNotAllowed();
        PaymentWindow storage window = _paymentWindows[msg.sender];
        if (a.windowCount == a.maxPaymentsPerMinute
            && block.timestamp - window.timestamps[window.head] < 60) {
            a.enabled = false;
            emit AgentEnabled(msg.sender, false);
            emit VelocityBrakeTripped(msg.sender);
            return (false, 0);
        }
        _checkBudget(a, amount);
        if (amount > a.perTxCap) revert AboveHardCap();
        _recipient(domainHash);
        if (a.windowCount < a.maxPaymentsPerMinute) {
            window.timestamps[(window.head + a.windowCount) % a.maxPaymentsPerMinute] = block.timestamp;
            ++a.windowCount;
        } else {
            window.timestamps[window.head] = block.timestamp;
            window.head = (window.head + 1) % a.maxPaymentsPerMinute;
        }
        a.windowStart = window.timestamps[window.head];
        if (amount <= a.autoApproveBelow) {
            _execute(msg.sender, domainHash, amount, ref);
            return (true, 0);
        }
        requestId = nextRequestId++;
        _requests[requestId] = PendingRequest({
            id: requestId, agent: msg.sender, domainHash: domainHash, amount: amount,
            ref: ref, createdAt: block.timestamp, expiresAt: block.timestamp + 1 hours,
            status: RequestStatus.Pending
        });
        _requestGeneration[requestId] = _generation[msg.sender];
        _pendingIds.push(requestId);
        _pendingIndex[requestId] = _pendingIds.length;
        emit ApprovalRequested(requestId, msg.sender, domainHash, amount, ref);
        return (false, requestId);
    }

    /// @notice Approve against current freeze, registration, whitelist, recipient and budget.
    /// @dev Requests reserve no funds or budget. Current hard-cap changes do not rewrite requests.
    function approveRequest(uint256 id) external onlyOwner nonReentrant {
        if (frozen) revert VaultFrozen();
        PendingRequest storage r = _pending(id);
        if (block.timestamp >= r.expiresAt) revert RequestExpired();
        Agent storage a = _registered(r.agent);
        if (!a.enabled) revert AgentDisabled();
        if (_requestGeneration[id] != _generation[r.agent]) revert StaleRequest();
        _resolve(r, RequestStatus.Approved);
        _execute(r.agent, r.domainHash, r.amount, r.ref);
        emit RequestApproved(id);
    }

    function vetoRequest(uint256 id) external onlyOwner {
        _resolve(_pending(id), RequestStatus.Vetoed);
        emit RequestVetoed(id);
    }

    function cancelRequest(uint256 id) external {
        PendingRequest storage r = _pending(id);
        if (msg.sender != r.agent) revert NotRequestAgent();
        _resolve(r, RequestStatus.Cancelled);
        emit RequestCancelled(id);
    }

    function expireRequest(uint256 id) external {
        PendingRequest storage r = _pending(id);
        if (block.timestamp < r.expiresAt) revert RequestNotExpired();
        _resolve(r, RequestStatus.Expired);
        emit RequestExpiredEvent(id);
    }

    /// @notice Agent accounting is stored raw; remaining is evaluated against the rolling day.
    function getAgent(address agent) external view returns (Agent memory agentData, uint256 remaining) {
        agentData = _registered(agent);
        remaining = remainingToday(agent);
    }

    function remainingToday(address agent) public view returns (uint256) {
        Agent storage a = _registered(agent);
        uint256 spent = block.timestamp >= a.dayStart + 1 days ? 0 : a.spentToday;
        return spent >= a.dailyBudget ? 0 : a.dailyBudget - spent;
    }

    function getPendingRequest(uint256 id) external view returns (PendingRequest memory) {
        return _requests[id];
    }

    /// @notice Active unresolved IDs, including expired-unprocessed requests. Order is unstable
    /// after resolution (swap-and-pop); use one block snapshot for consistent pagination.
    function getPendingRequests(uint256 offset, uint256 limit) external view returns (uint256[] memory ids) {
        uint256 n = _pageLength(_pendingIds.length, offset, limit);
        ids = new uint256[](n);
        for (uint256 i; i < n; ++i) ids[i] = _pendingIds[offset + i];
    }

    /// @notice Current registrations; ordering changes on removal.
    function getAgents(uint256 offset, uint256 limit) external view returns (address[] memory agents) {
        uint256 n = _pageLength(_agentList.length, offset, limit);
        agents = new address[](n);
        for (uint256 i; i < n; ++i) agents[i] = _agentList[offset + i];
    }

    function agentList() external view returns (address[] memory) { return _agentList; }
    function vaultBalance() public view returns (uint256) { return usdc.balanceOf(address(this)); }

    /// @notice Raw whitelist membership; a vetted recipient is required even when enforcement is off.
    function isDomainAllowed(bytes32 domainHash) external view returns (bool) { return _domainAllowed[domainHash]; }

    function _registered(address agent) private view returns (Agent storage a) {
        if (agent == address(0)) revert ZeroAddress();
        if (_agentIndex[agent] == 0) revert UnknownAgent();
        return _agents[agent];
    }

    function _validateRules(AgentRules calldata rules) private pure {
        if (rules.maxPaymentsPerMinute > 100) revert MaxPaymentsPerMinuteExceeded();
        if (rules.autoApproveBelow > rules.perTxCap || rules.perTxCap > rules.dailyBudget
            || rules.maxPaymentsPerMinute == 0) revert InvalidRules();
    }

    function _setRules(Agent storage a, AgentRules calldata rules) private {
        a.dailyBudget = rules.dailyBudget;
        a.perTxCap = rules.perTxCap;
        a.autoApproveBelow = rules.autoApproveBelow;
        a.maxPaymentsPerMinute = rules.maxPaymentsPerMinute;
    }

    function _setDomainAllowed(bytes32 domainHash, bool allowed) private {
        if (allowed && domainRecipient[domainHash] == address(0)) revert MissingRecipient();
        _domainAllowed[domainHash] = allowed;
        emit DomainAllowed(domainHash, allowed);
    }

    function _recipient(bytes32 domainHash) private view returns (address recipient) {
        if (whitelistEnforced && !_domainAllowed[domainHash]) revert DomainNotAllowed();
        recipient = domainRecipient[domainHash];
        if (recipient == address(0)) revert MissingRecipient();
    }

    function _checkBudget(Agent storage a, uint256 amount) private {
        if (block.timestamp >= a.dayStart + 1 days) {
            a.spentToday = 0;
            a.dayStart = block.timestamp;
        }
        if (a.spentToday > a.dailyBudget || amount > a.dailyBudget - a.spentToday) revert DailyBudgetExceeded();
    }

    function _execute(address agent, bytes32 domainHash, uint256 amount, bytes32 ref) private {
        Agent storage a = _agents[agent];
        _checkBudget(a, amount);
        address recipient = _recipient(domainHash);
        if (amount > vaultBalance()) revert InsufficientBalance();
        a.spentToday += amount;
        a.totalSpent += amount;
        ++a.totalCalls;
        usdc.safeTransfer(recipient, amount);
        emit PaymentExecuted(agent, domainHash, recipient, amount, ref);
    }

    function _pending(uint256 id) private view returns (PendingRequest storage r) {
        r = _requests[id];
        if (r.status != RequestStatus.Pending) revert RequestNotPending();
    }

    function _resolve(PendingRequest storage r, RequestStatus status) private {
        r.status = status;
        uint256 index = _pendingIndex[r.id] - 1;
        uint256 last = _pendingIds[_pendingIds.length - 1];
        _pendingIds[index] = last;
        _pendingIndex[last] = index + 1;
        _pendingIds.pop();
        delete _pendingIndex[r.id];
    }

    function _pageLength(uint256 length, uint256 offset, uint256 limit) private pure returns (uint256) {
        if (offset >= length) return 0;
        uint256 available = length - offset;
        return limit < available ? limit : available;
    }
}
