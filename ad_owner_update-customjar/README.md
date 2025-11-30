# AD Group Owner Update - Custom JAR

A Java application that automates the process of updating Active Directory group owners through Saviynt Identity Governance and Administration (IGA) platform.

## Overview

This application integrates with Saviynt's ECM (Enterprise Access Management) APIs to process provisioning tasks and update Active Directory group ownership information. It retrieves pending tasks from Saviynt, validates the requests, updates the AD group's `managedBy` attribute, and reports the status back to Saviynt.

## Features

- **Automated Task Processing**: Retrieves and processes pending provisioning tasks from Saviynt
- **Active Directory Integration**: Direct LDAP connection to update group ownership
- **Validation & Error Handling**:
    - Validates user and group existence in AD
    - Checks for required fields in requests
    - Comprehensive error reporting back to Saviynt
- **Pagination Support**: Handles large volumes of tasks through paginated API calls
- **Audit Trail**: Updates AD group notes with request details and timestamps
- **Task Status Management**: Automatically updates task status in Saviynt upon completion or failure

## Architecture

### Workflow

1. **Retrieve Tasks**: Fetches pending tasks from Saviynt for a specific security system
2. **Get Request Details**: Retrieves detailed metadata for each access request
3. **Validate**: Checks if the new owner and target group exist in Active Directory
4. **Update AD**: Modifies the `managedBy` attribute of the AD group
5. **Report Status**: Updates the task status in Saviynt with success or failure details

### Key Components

- **getTasks()**: Retrieves pending provisioning tasks from Saviynt with pagination
- **getAccessRequestMetadata()**: Fetches detailed request information including dynamic attributes
- **userExistsByDN()**: Validates user existence in Active Directory
- **groupExistsByDN()**: Validates group existence in Active Directory
- **commitOwnerChange()**: Updates the AD group's managedBy and info attributes
- **updateTaskStatus()**: Reports task completion status back to Saviynt

## Prerequisites

- Java 8 or higher
- Maven 3.6+
- Access to Active Directory (LDAP/LDAPS)
- Saviynt ECM instance with API access
- Network connectivity to both AD and Saviynt

## Dependencies

```xml
<!-- UnboundID LDAP SDK -->
<dependency>
    <groupId>com.unboundid</groupId>
    <artifactId>unboundid-ldapsdk</artifactId>
    <version>6.0.5</version>
</dependency>

<!-- Unirest Java HTTP Client -->
<dependency>
    <groupId>com.konghq</groupId>
    <artifactId>unirest-java</artifactId>
    <version>3.14.5</version>
</dependency>

<!-- Jackson JSON Processing -->
<dependency>
    <groupId>com.fasterxml.jackson.core</groupId>
    <artifactId>jackson-databind</artifactId>
    <version>2.17.1</version>
</dependency>

<!-- Environment Variable Management -->
<dependency>
    <groupId>io.github.cdimascio</groupId>
    <artifactId>dotenv-java</artifactId>
    <version>2.2.0</version>
</dependency>
```

## Configuration

Create a `.env` file in the project root with the following variables:

```properties
# Saviynt Configuration
SAVIYNT_URL=https://your-saviynt-instance.com
SAVIYNT_PATH=api/v5
SAVIYNT_BEARER_TOKEN=your_bearer_token_here

# Active Directory Configuration
LDAP_HOST=ldaps://your-ad-server.domain.com:636
BINDDN=CN=ServiceAccount,OU=Service Accounts,DC=domain,DC=com
BINDPASSWORD=your_service_account_password
```

### Configuration Parameters

| Parameter | Description | Example |
|-----------|-------------|---------|
| `SAVIYNT_URL` | Base URL of your Saviynt instance | `https://company.saviyntcloud.com` |
| `SAVIYNT_PATH` | API path version | `api/v5` |
| `SAVIYNT_BEARER_TOKEN` | API authentication token | Generated from Saviynt |
| `LDAP_HOST` | AD server URL (use ldaps:// for secure) | `ldaps://dc01.domain.com:636` |
| `BINDDN` | Service account Distinguished Name | `CN=svc_saviynt,OU=Services,DC=corp,DC=com` |
| `BINDPASSWORD` | Service account password | - |

### Hardcoded Configuration

The following values are currently hardcoded in the application:

```java
String taskStatus = "PENDING";      // Status of tasks to process
String securitySystemKey = "520";   // Security system identifier in Saviynt
```

Modify these in the `ADGroupOwnerUpdate` class constructor as needed.

## Installation

### 1. Clone the Repository

```bash
git clone <repository-url>
cd ad_owner_update-customjar
```

### 2. Configure Environment

Create and configure your `.env` file:

```bash
cp .env.example .env
# Edit .env with your credentials
```

### 3. Build the Project

```bash
mvn clean package
```

This will create a JAR file in the `target/` directory.

### 4. Run the Application

```bash
java -jar target/ad_group_owner_update-customjar-1.0-SNAPSHOT.jar
```

## Usage

### Manual Execution

```bash
java -cp target/ad_group_owner_update-customjar-1.0-SNAPSHOT.jar \
  saviynt.khc.adgroupownerupdate.ADGroupOwnerUpdate
```

### Scheduled Execution

For automated processing, schedule the application using:

- **Linux/Unix**: Cron job
- **Windows**: Task Scheduler
- **Enterprise**: Jenkins, Airflow, or other orchestration tools

Example cron entry (runs every 15 minutes):
```cron
*/15 * * * * /usr/bin/java -jar /path/to/ad_group_owner_update-customjar-1.0-SNAPSHOT.jar >> /var/log/ad-owner-update.log 2>&1
```

## Expected Request Structure

The application expects access requests in Saviynt with the following dynamic attributes:

| Attribute | Description | Required |
|-----------|-------------|----------|
| `owner` | Username of the new group owner | Yes |
| `addistingushedname` | Distinguished Name of the new owner | Yes |
| `group` | Distinguished Name of the AD group | Yes |

### Example Request in Saviynt

```json
{
  "requestor": "john.doe",
  "dynamicattributes": [
    {
      "name": "owner",
      "value": "jane.smith"
    },
    {
      "name": "addistingushedname",
      "value": "CN=Jane Smith,OU=Users,DC=corp,DC=com"
    },
    {
      "name": "group",
      "value": "CN=Finance_Team,OU=Groups,DC=corp,DC=com"
    }
  ]
}
```

## Task Status Codes

The application uses the following Saviynt task status codes:

| Status Code | Description |
|-------------|-------------|
| `3` | Success - Owner updated successfully |
| `8` | Failed - Unable to update owner |

## Error Handling

The application handles various error scenarios:

- **Missing Group DN**: Task fails with message "Group DN is missing for request {requestId}"
- **Missing Owner DN**: Task fails with message "Owner DN is missing for request {requestId}"
- **User Not Found**: Task fails with message "New owner does not exist on AD"
- **Group Not Found**: Task fails with message "AD group does not exist on AD"
- **Update Failure**: Task fails with message "Unable to commit the changes to AD"

All errors are logged to console and reported back to Saviynt via the task status update.

## Logging

The application outputs detailed logs to `System.out` and `System.err`:

- Task retrieval and pagination status
- Request processing details
- LDAP connection status
- Success/failure of AD updates
- API call responses

### Sample Log Output

```
Saviynt API Call to get tasks started!
Connecting through LDAP using JNDI....
Connected to AD successfully!
Processing Request ID: 12345
Requestor: john.doe
Owner Username: jane.smith
New Owner DN: CN=Jane Smith,OU=Users,DC=corp,DC=com
Group DN: CN=Finance_Team,OU=Groups,DC=corp,DC=com
Task ID: 67890
✓ Successfully updated group: CN=Finance_Team,OU=Groups,DC=corp,DC=com
  New owner: CN=Jane Smith,OU=Users,DC=corp,DC=com
API Call started to update tasks in Saviynt!
```

## Security Considerations

- **Credential Storage**: Never commit `.env` file to version control
- **LDAPS**: Use secure LDAP (ldaps://) for production environments
- **Service Account**: Use a dedicated service account with minimal required permissions
- **Token Management**: Rotate Saviynt bearer tokens regularly
- **Network Security**: Ensure secure network connectivity between application and AD/Saviynt

### Recommended AD Permissions

The service account should have:
- Read permissions on user and group objects
- Write permissions on `managedBy` and `info` attributes for target groups
- No other elevated permissions

## Troubleshooting

### Common Issues

**Issue**: `javax.naming.AuthenticationException`
- **Cause**: Invalid BINDDN or BINDPASSWORD
- **Solution**: Verify credentials and ensure service account is not locked

**Issue**: `Connection refused to LDAP server`
- **Cause**: Network connectivity or incorrect LDAP_HOST
- **Solution**: Check firewall rules and verify LDAP server address

**Issue**: `Invalid payload received`
- **Cause**: JSON formatting error in API request
- **Solution**: Check for special characters in comment strings

**Issue**: Tasks not found
- **Cause**: No tasks with specified status or security system
- **Solution**: Verify `taskStatus` and `securitySystemKey` configuration

## Development

### Project Structure

```
ad_owner_update-customjar/
├── src/
│   └── main/
│       └── java/
│           └── saviynt/
│               └── khc/
│                   └── adgroupownerupdate/
│                       └── ADGroupOwnerUpdate.java
├── pom.xml
├── .env
└── README.md
```

### Building from Source

```bash
# Clean build
mvn clean compile

# Run tests (if available)
mvn test

# Package JAR
mvn package

# Package with dependencies
mvn assembly:single
```

## Support

For issues or questions:
- Create an issue in the repository
- Contact the development team
- Review Saviynt API documentation: [Saviynt Docs](https://docs.saviyntcloud.com)

## Contributing

1. Fork the repository
2. Create a feature branch (`git checkout -b feature/improvement`)
3. Commit your changes (`git commit -am 'Add new feature'`)
4. Push to the branch (`git push origin feature/improvement`)
5. Create a Pull Request

## Changelog

### Version 1.0.0
- Initial release
- Core functionality for AD group owner updates
- Saviynt ECM integration
- LDAP/Active Directory integration
- Pagination support for task retrieval
- Comprehensive error handling and logging