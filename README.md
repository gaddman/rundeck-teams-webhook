Rundeck notification plugin to send a message to a Microsoft Teams channel. Uses a webhook URL.

![Example success output](success.png)

![Example failure output](failure.png)


## Installation
Copy `rundeck-teams-webhook.groovy` to /var/lib/rundeck/libext, or install via the Rundeck web interface.

## Configuration
1. To create a webhook URL in MS Teams: Manage Channel → Connectors and add the _Incoming Webhook_ connector.
1. Add as a notification.

![Configuration](configure.png)

### Notes
- Supports proxy usage if set on the JVM, eg with `-Dhttps.proxyHost=<proxy_host> -Dhttps.proxyPort=<proxy_port>`.
