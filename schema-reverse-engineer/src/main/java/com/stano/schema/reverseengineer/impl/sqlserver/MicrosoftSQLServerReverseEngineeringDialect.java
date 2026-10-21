package com.stano.schema.reverseengineer.impl.sqlserver;

import com.stano.schema.model.Schema;
import com.stano.schema.reverseengineer.impl.common.ReverseEngineeringDialect;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * SQL SERVER, READ - the half that was missing (owner, 21 X 2026).
 *
 * <p>schema-java could already EMIT DDL for SQL Server and could only READ H2 and PostgreSQL, so a capture against a real SQL Server refused with
 * "Unsupported database for reverse engineering". The interface is three methods, and this class is the smallest honest answer to them.
 *
 * <p>THE DEFAULT SCHEMA IS {@code dbo}, which is where SQL Server puts a table created without one - and the metadata calls in the shared reader take it as
 * the schema name, so a database built by an ordinary script is found without anybody naming it.
 *
 * <p>CONSTRAINTS ARE NOT READ YET, and that is stated rather than faked: the check constraints of a SQL Server table live in
 * {@code sys.check_constraints} joined through {@code sys.objects}, and this class does not implement that yet. A capture therefore reports the columns,
 * the types, the primary key and the indexes - and NOT the check constraints. The method is here, empty, so the next person finds a named hole instead of a
 * silence.
 */
public class MicrosoftSQLServerReverseEngineeringDialect implements ReverseEngineeringDialect {

    @Override
    public String productName() {
        return "Microsoft SQL Server";
    }

    @Override
    public String defaultSchema() {
        return "dbo";
    }

    @Override
    public void populateConstraints(Schema schema, Connection connection, String schemaName) throws SQLException {
        // NOT IMPLEMENTED, deliberately and visibly: see the class comment. Reading sys.check_constraints is a separate piece of work with its own
        // measurement, and inventing a query nobody ran would be worse than an empty method that says so.
    }
}
