package rs.moma.janus.kredenac.plugins

import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import rs.moma.janus.kredenac.tables.RefreshTokenTable
import org.postgresql.ssl.SingleCertValidatingFactory
import rs.moma.janus.kredenac.tables.CredentialTable
import org.jetbrains.exposed.v1.jdbc.SchemaUtils
import rs.moma.janus.kredenac.tables.FilesTable
import rs.moma.janus.kredenac.tables.NotesTable
import rs.moma.janus.kredenac.tables.UserTable
import org.jetbrains.exposed.v1.jdbc.Database
import rs.moma.janus.kredenac.common.vault
import com.zaxxer.hikari.HikariDataSource
import rs.moma.janus.kredenac.common.text
import rs.moma.janus.kredenac.common.Env
import com.zaxxer.hikari.HikariConfig

fun configureDatabase(authority: String) {
    val dbHost = Env.get("POSTGRES_HOST", "localhost")
    val dbName = vault.text("POSTGRES_DB")
    val dbPort = Env.get("POSTGRES_PORT")

    val hikariConfig = HikariConfig().apply {
        jdbcUrl = "jdbc:postgresql://$dbHost:$dbPort/$dbName"
        username = vault.text("POSTGRES_USER")
        password = vault.text("POSTGRES_PASSWORD")
        driverClassName = "org.postgresql.Driver"
        maximumPoolSize = 10
        addDataSourceProperty("sslmode", "verify-full")
        addDataSourceProperty("sslfactory", SingleCertValidatingFactory::class.java.name)
        addDataSourceProperty("sslfactoryarg", authority)
    }
    val dataSource = HikariDataSource(hikariConfig)
    Database.connect(dataSource)

    transaction {
        val tables = arrayOf(UserTable, CredentialTable, RefreshTokenTable, NotesTable, FilesTable)
        SchemaUtils.create(tables = tables)
        SchemaUtils.addMissingColumnsStatements(tables = tables).forEach { exec(it) }
    }
}
