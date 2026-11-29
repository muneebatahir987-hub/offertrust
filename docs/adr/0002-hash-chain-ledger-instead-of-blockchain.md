# 0002: Hash-Chain Audit Ledger Instead of Live Blockchain

We use a SHA-256 hash-chained `AuditEntry` ledger inside the Spring Boot database instead of a live Web3/Solidity testnet so every verification and blacklist decision is cryptographically tamper-evident and verifiable via API/UI without risking wallet, RPC, or gas failures before the hackathon deadline.
