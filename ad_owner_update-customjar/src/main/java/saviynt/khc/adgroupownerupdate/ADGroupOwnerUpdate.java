package saviynt.khc.adgroupownerupdate;

import com.unboundid.ldap.sdk.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.HashMap;

import kong.unirest.Unirest;
import kong.unirest.HttpResponse;

import javax.naming.*;
import javax.naming.directory.*;
import javax.naming.directory.Attribute;
import javax.naming.ldap.*;
import java.util.*;
import io.github.cdimascio.dotenv.Dotenv;


public class ADGroupOwnerUpdate {


    // Load .env once
    private static final Dotenv dotenv = Dotenv.load();

    //Saviynt connection parameters
    String url = dotenv.get("SAVIYNT_URL");
    String path = dotenv.get("SAVIYNT_PATH");
    String bearerToken = dotenv.get("SAVIYNT_BEARER_TOKEN");
    // AD connection parameters
    String ldapHost = dotenv.get("LDAP_HOST"); // Use ldaps://XXXX:636 for secure connection
    String bindDN = dotenv.get("BINDDN"); // e.g., "CN=Admin,OU=Users,DC=example,DC=com"
    String bindPassword = dotenv.get("BINDPASSWORD");
    //Task status that will be provisioned
    String taskStatus = "PENDING";
    //System key where the tasks will be taken
    String securitySystemKey = "520";

    public void updateOwner() {

        //Get all task details
        List<Map<String, String>> arrayOfTasks = getTasks(url, path, bearerToken, taskStatus, securitySystemKey);
        //Get access request metadata from previous pulled tasks
        List<Map<String, Object>> arrayOfRequests = getAccessRequestMetadata(arrayOfTasks, url, path, bearerToken);

        if (arrayOfRequests.isEmpty()) {
            return;
        }

        boolean success = false;

        String additionalComments;

        LdapContext ctx = jdniLdapContext(ldapHost,bindDN, bindPassword );

        for (Map<String, Object> request : arrayOfRequests) {
            // Extract values at request level (outside dynamicattributes)
            String requestId = String.valueOf(request.get("REQUESTID"));
            String requestor = (String) request.get("requestor");
            String taskid = String.valueOf(request.get("TASKID"));

            // Extract dynamicattributes map
            Map<String, Object> dynamicAttributes =
                    (Map<String, Object>) request.get("dynamicattributes");


            // Extract values from INSIDE dynamicattributes
            String ownerUsername = (String) dynamicAttributes.get("owner");
            String newOwnerDN = (String) dynamicAttributes.get("addistingushedname");
            String groupDN = (String) dynamicAttributes.get("group");

            System.out.println("Processing Request ID: " + requestId);
            System.out.println("Requestor: " + requestor); // Outside dynamicattributes
            System.out.println("Owner Username: " + ownerUsername); // Inside dynamicattributes
            System.out.println("New Owner DN: " + newOwnerDN); // Inside dynamicattributes
            System.out.println("Group DN: " + groupDN); // Inside dynamicattributes
            System.out.println("Task ID: " + taskid); // Inside dynamicattributes

            // Validate required fields
            if (groupDN == null || groupDN.isEmpty()) {
                System.err.println("Group DN is missing for request " + requestId);
                additionalComments = "Group DN is missing for request " + requestId;
                updateTaskStatus(url, path, bearerToken, success, taskid, additionalComments);
                continue;
            }

            if (newOwnerDN == null || newOwnerDN.isEmpty()) {
                System.err.println("Owner DN is missing for request " + requestId);
                additionalComments = "Owner DN is missing for request " + requestId;
                updateTaskStatus(url, path, bearerToken, success, taskid, additionalComments);
                continue;
            }

            if (!userExistsByDN(newOwnerDN, ctx)) {
                System.err.println("New owner does not exist on AD. Request " + requestId);
                additionalComments = "New owner does not exist on AD. Request " + requestId;
                updateTaskStatus(url, path, bearerToken, success, taskid, additionalComments);
                continue;
            }

            if (!groupExistsByDN(groupDN, ctx)) {
                System.err.println("AD group does not exist on AD. Request " + requestId);
                additionalComments = "AD group does not exist on AD. Request " + requestId;
                updateTaskStatus(url, path, bearerToken, success, taskid, additionalComments);
                continue;
            }

            if (commitOwnerChange(newOwnerDN, requestId, groupDN, ctx)) {
                additionalComments = "No errors found in request " + requestId;
                updateTaskStatus(url, path, bearerToken, true, taskid, additionalComments);

            } else {
                additionalComments = "Unable to commit the changes to AD for request " + requestId;
                updateTaskStatus(url, path, bearerToken, true, taskid, additionalComments);
            }
        }
    }

    public void updateTaskStatus(String url, String path, String bearerToken, boolean success, String taskId, String
            additionalComments) {
        System.out.println("API Call started to update tasks in Saviynt!");

        String taskID = taskId;
        String successfulComments = "Completed by AD group owner JAR automation: " + additionalComments;
        String unSuccessfulComments = "Owner was not updated properly - Reason: " + additionalComments;
        String successfulstatus = "3";
        String unSuccessfulstatus = "8";

        try {
            if (success) {
                String body = String.format(
                        "{\"taskKeyToUpdate\":[{\"taskid\":\"%s\",\"provisioningMetadata\":\"%s\",\"comments\":\"%s\",\"provisioningComments\":\"%s\",\"status\":\"%s\"}]}",
                        taskID,
                        successfulComments,  // Use appropriate variable
                        successfulComments,              // Use appropriate variable
                        successfulComments,  // Use appropriate variable
                        successfulstatus
                );
                HttpResponse<String> response = Unirest.post(url + "/ECM/" + path + "/updateTasks")
                        .header("Authorization", "Bearer " + bearerToken)
                        .header("Content-Type", "application/json")
                        .body(body)
                        .asString();

                System.out.println(response.getBody());
            } else {
                String body = String.format(
                        "{\"taskKeyToUpdate\":[{\"taskid\":\"%s\",\"provisioningMetadata\":\"%s\",\"comments\":\"%s\",\"provisioningComments\":\"%s\",\"status\":\"%s\"}]}",
                        taskID,
                        unSuccessfulComments,  // Use appropriate variable
                        unSuccessfulComments,              // Use appropriate variable
                        unSuccessfulComments,  // Use appropriate variable
                        unSuccessfulstatus
                );

                HttpResponse<String> response = Unirest.post(url + "/ECM/" + path + "/updateTasks")
                        .header("Authorization", "Bearer " + bearerToken)
                        .header("Content-Type", "application/json")
                        .body(body)
                        .asString();
            }
        } catch (Exception e) {
            System.err.println("Error updating task status on updateTaskStatus method: " + e.getMessage());
            e.printStackTrace();
        }
    }

    public LdapContext jdniLdapContext(String LDAP_HOST, String BINDDN, String BINDPASSWORD) {

        System.out.println("Connecting through LDAP using JNDI....");

        LdapContext ctx = null;

        try {
            // Set up the environment for creating the initial context
            Hashtable<String, String> env = new Hashtable<>();
            env.put(Context.INITIAL_CONTEXT_FACTORY, "com.sun.jndi.ldap.LdapCtxFactory");
            env.put(Context.PROVIDER_URL, ldapHost);
            env.put(Context.SECURITY_AUTHENTICATION, "simple");
            env.put(Context.SECURITY_PRINCIPAL, bindDN);
            env.put(Context.SECURITY_CREDENTIALS, bindPassword);

            // Create the initial context
            ctx = new InitialLdapContext(env, null);
            System.out.println("Connected to AD successfully!");
            return ctx;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    public boolean commitOwnerChange(String newOwnerDN, String requestId, String groupDN, LdapContext ctx) {
        try {
            // Create modifications to change managedBy and info (notes) attributes
            ModificationItem[] mods = new ModificationItem[2];

            // Modification 1: Update managedBy
            mods[0] = new ModificationItem(DirContext.REPLACE_ATTRIBUTE,
                    new BasicAttribute("managedBy", newOwnerDN));

            // Modification 2: Add notes/description
            String notes = "Group owner updated by Saviynt through request " + requestId + " on " + new java.util.Date();
            mods[1] = new ModificationItem(DirContext.REPLACE_ATTRIBUTE,
                    new BasicAttribute("info", notes)); // or use "description" attribute

            // Apply all modifications
            ctx.modifyAttributes(groupDN, mods);

            System.out.println("✓ Successfully updated group: " + groupDN);
            System.out.println("  New owner: " + newOwnerDN);

            return true;

        } catch (NamingException e) {
            System.err.println("✗ Failed to update group: " + groupDN);
            System.err.println("  Error: " + e.getMessage());
            return false;
        }
    }


    public List<Map<String, String>> getTasks(String url, String path, String bearerToken, String taskStatus, String securitySystemKey) {
        System.out.println("Saviynt API Call to get tasks started!");

        List<Map<String, String>> arrayOfTasks = new ArrayList<>();
        String[] customAttributes = {"REQUESTKEY", "REQUESTID", "TASKID"};
        int max = 200;
        int offset = 0;

        try {
            while (true) {
                String body = String.format(
                        "{\"TASKSTATUS\":\"%s\",\"securitysystem\":\"%s\",\"max\":%d,\"offset\":%d}",
                        taskStatus, securitySystemKey, max, offset
                );

                HttpResponse<String> response = Unirest.post(url + "/ECM/" + path + "/fetchTasks")
                        .header("Authorization", "Bearer " + bearerToken)
                        .header("Content-Type", "application/json")
                        .body(body)
                        .asString();


                int tasksInPage = paginationCountHandler(response);

                if (tasksInPage <= 0) {
                    System.out.println("Tasks not found!");
                    break;
                }

                arrayOfTasks.addAll(getTaskAttributes(response, customAttributes));
                System.out.println("Array of tasks from getTasks method: " + arrayOfTasks);

                offset += max;

                System.err.println("Moving to next page: max:" + max + ", offset:" + offset);
            }


        } catch (Exception e) {
            System.err.println("Error calling getTasks Saviynt API: " + e);
            e.printStackTrace();
        }

        return arrayOfTasks;
    }

    public boolean userExistsByDN(String userDN, LdapContext ctx) {
        try {
            Attributes attrs = ctx.getAttributes(userDN);
            Attribute oc = attrs.get("objectClass");

            return oc != null && oc.contains("user");

        } catch (Exception e) {
            return false;
        }
    }

    public boolean groupExistsByDN(String groupDN, LdapContext ctx) {
        try {
            Attributes attrs = ctx.getAttributes(groupDN);
            Attribute oc = attrs.get("objectClass");
            return oc != null && oc.contains("group");
        } catch (Exception e) {
            return false;
        }
    }

    public int paginationCountHandler(HttpResponse<String> response) {
        try {
            ObjectMapper mapper = new ObjectMapper();
            JsonNode root = mapper.readTree(response.getBody());

            // Safely get the tasks array
            JsonNode tasksNode = root.get("tasks");
            if (tasksNode != null && tasksNode.isArray()) {
                return tasksNode.size();
            }
            return 0;
        } catch (Exception e) {
            System.err.println("Error parsing JSON in paginationCountHandler: " + e.getMessage());
            return 0; // fail-safe
        }
    }

    public List<Map<String, String>> getTaskAttributes(HttpResponse<String> response, String[] attributeNames) {
        List<Map<String, String>> tasksAttributes = new ArrayList<>();

        try {
            ObjectMapper mapper = new ObjectMapper();
            JsonNode root = mapper.readTree(response.getBody());

            JsonNode tasksNode = root.get("tasks");
            if (tasksNode != null && tasksNode.isArray()) {
                for (JsonNode task : tasksNode) {
                    Map<String, String> taskMap = new HashMap<>();
                    for (String attr : attributeNames) {
                        if (task.has(attr)) {
                            taskMap.put(attr, task.get(attr).asText());
                        } else {
                            taskMap.put(attr, null); // or skip by not putting
                        }
                    }
                    tasksAttributes.add(taskMap);
                }
            }
        } catch (Exception e) {
            System.err.println("Error parsing tasks: " + e.getMessage());
        }

        return tasksAttributes;
    }


    public List<Map<String, Object>> getAccessRequestMetadata(
            List<Map<String, String>> requestMetadata, String url, String path, String bearerToken) {

        List<Map<String, Object>> allRequestsData = new ArrayList<>();

        try {
            // Loop through each map in the requestMetadata list
            for (Map<String, String> request : requestMetadata) {
                String requestKey = request.get("REQUESTKEY"); // assuming key exists
                String requestId = request.get("REQUESTID");
                String taskId = request.get("TASKID");

                if (requestKey == null) continue; // skip if missing

                // Build JSON body dynamically
                String body = String.format("{\"requestkey\":\"%s\"}", requestKey);

                HttpResponse<String> response = Unirest.post(url + "/ECM/" + path + "/fetchRequestHistoryDetails")
                        .header("Authorization", "Bearer " + bearerToken)
                        .header("Content-Type", "application/json")
                        .body(body)
                        .asString();

                // Parse dynamic attributes (or any other attributes)
                List<Map<String, Object>> dynamicAttributes = parseRequestWithDynamicAttributes(response);

                //Adding previous values gathered from getTasks method
                Map<String, Object> firstMap = dynamicAttributes.get(0);
                // Add new key/value pairs
                firstMap.put("REQUESTID", requestId);
                firstMap.put("TASKID", taskId);

                // You can merge with other data if needed
                for (Map<String, Object> attrMap : dynamicAttributes) {
                    allRequestsData.add(attrMap);
                }
            }
        } catch (Exception e) {
            System.err.println("Error fetching access request metadata: " + e.getMessage());
            e.printStackTrace();
        }

        return allRequestsData;
    }


    public List<Map<String, Object>> parseRequestWithDynamicAttributes(HttpResponse<String> response) {
        Map<String, Object> requestMap = new HashMap<>();

        try {
            ObjectMapper mapper = new ObjectMapper();
            JsonNode root = mapper.readTree(response.getBody());
            JsonNode requestHistory = root.path("requestHistoryDetails");

            // Top-level fields
            requestMap.put("requestor", requestHistory.path("requestor").asText(null));

            // Nested dynamic attributes map
            Map<String, String> dynamicAttributesMap = new HashMap<>();
            JsonNode dynamicAttributes = requestHistory.path("dynamicattributes");
            if (dynamicAttributes.isArray()) {
                for (JsonNode attrNode : dynamicAttributes) {
                    String name = attrNode.path("name").asText(null);
                    String value = attrNode.path("value").asText(null);
                    if (name != null) {
                        dynamicAttributesMap.put(name, value);
                    }
                }
            }

            requestMap.put("dynamicattributes", dynamicAttributesMap);

        } catch (Exception e) {
            System.err.println("Error parsing dynamic attributes: " + e.getMessage());
            e.printStackTrace();
        }

        return Collections.singletonList(requestMap);
    }


    public static void main(String[] args) {
        ADGroupOwnerUpdate job = new ADGroupOwnerUpdate();
        job.updateOwner();
    }
}


