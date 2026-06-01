#!/bin/sh
set -eu

REGION="${AWS_DEFAULT_REGION:-us-east-1}"
ORDER_TOPIC_NAME="order-events"
ORDER_QUEUE_NAME="order-events-queue"
ORDER_DLQ_NAME="order-events-dlq"
PAYMENT_TOPIC_NAME="payment-events"
PAYMENT_QUEUE_NAME="payment-events-queue"
PAYMENT_DLQ_NAME="payment-events-dlq"
PAYMENT_REQUESTS_TOPIC_NAME="payment-requests"
PAYMENT_REQUESTS_QUEUE_NAME="payment-requests-queue"
PAYMENT_REFUND_REQUESTS_TOPIC_NAME="payment-refund-requests"
PAYMENT_REFUND_REQUESTS_QUEUE_NAME="payment-refund-requests-queue"
INVENTORY_REQUESTS_TOPIC_NAME="inventory-reservation-requests"
INVENTORY_REQUESTS_QUEUE_NAME="inventory-reservation-requests-queue"
DELIVERY_EVENTS_TOPIC_NAME="delivery-events"
DELIVERY_EVENTS_QUEUE_NAME="delivery-events-queue"
DELIVERY_EVENTS_DLQ_NAME="delivery-events-dlq"
USER_REGISTERED_TOPIC_NAME="user-registered-events"
USER_REGISTERED_QUEUE_NAME="user-registered-events-queue"
RESTAURANT_EVENTS_TOPIC_NAME="restaurant-events"
NOTIFICATION_QUEUE_NAME="notification-queue"


queue_url() {
  awslocal sqs get-queue-url --queue-name "$1" --query 'QueueUrl' --output text
}

queue_arn() {
  awslocal sqs get-queue-attributes --queue-url "$1" --attribute-names QueueArn --query 'Attributes.QueueArn' --output text
}

create_topic() {
  awslocal sns create-topic --name "$1" --query 'TopicArn' --output text
}

subscribe_queue() {
  TOPIC_ARN="$1"
  QUEUE_URL="$2"
  QUEUE_ARN="$3"

  set_queue_policy "$QUEUE_URL" "$QUEUE_ARN" "$TOPIC_ARN"

  subscribe_queue_without_policy "$TOPIC_ARN" "$QUEUE_ARN"
}

set_queue_policy() {
  QUEUE_URL="$1"
  QUEUE_ARN="$2"
  shift 2

  INDEX=0
  STATEMENTS=""
  for TOPIC_ARN in "$@"; do
    if [ -n "$STATEMENTS" ]; then
      STATEMENTS="${STATEMENTS},"
    fi
    STATEMENTS="${STATEMENTS}{\"Sid\":\"AllowSnsPublish${INDEX}\",\"Effect\":\"Allow\",\"Principal\":\"*\",\"Action\":\"SQS:SendMessage\",\"Resource\":\"${QUEUE_ARN}\",\"Condition\":{\"ArnEquals\":{\"aws:SourceArn\":\"${TOPIC_ARN}\"}}}"
    INDEX=$((INDEX + 1))
  done

  POLICY="{\"Version\":\"2012-10-17\",\"Statement\":[${STATEMENTS}]}"

  awslocal sqs set-queue-attributes \
    --queue-url "$QUEUE_URL" \
    --attributes Policy="$POLICY" >/dev/null
}

subscribe_queue_without_policy() {
  TOPIC_ARN="$1"
  QUEUE_ARN="$2"

  awslocal sns subscribe \
    --topic-arn "$TOPIC_ARN" \
    --protocol sqs \
    --notification-endpoint "$QUEUE_ARN" \
    --attributes RawMessageDelivery=true >/dev/null
}

ORDER_DLQ_URL=$(awslocal sqs create-queue --queue-name "$ORDER_DLQ_NAME" --query 'QueueUrl' --output text)
ORDER_DLQ_ARN=$(queue_arn "$ORDER_DLQ_URL")
ORDER_REDRIVE=$(cat <<EOF
{"deadLetterTargetArn":"${ORDER_DLQ_ARN}","maxReceiveCount":"3"}
EOF
)
ORDER_QUEUE_URL=$(awslocal sqs create-queue \
  --queue-name "$ORDER_QUEUE_NAME" \
  --attributes VisibilityTimeout=1,ReceiveMessageWaitTimeSeconds=1,RedrivePolicy="$ORDER_REDRIVE" \
  --query 'QueueUrl' --output text)
ORDER_QUEUE_ARN=$(queue_arn "$ORDER_QUEUE_URL")
ORDER_TOPIC_ARN=$(create_topic "$ORDER_TOPIC_NAME")
subscribe_queue "$ORDER_TOPIC_ARN" "$ORDER_QUEUE_URL" "$ORDER_QUEUE_ARN"

PAYMENT_DLQ_URL=$(awslocal sqs create-queue --queue-name "$PAYMENT_DLQ_NAME" --query 'QueueUrl' --output text)
PAYMENT_DLQ_ARN=$(queue_arn "$PAYMENT_DLQ_URL")
PAYMENT_REDRIVE=$(cat <<EOF
{"deadLetterTargetArn":"${PAYMENT_DLQ_ARN}","maxReceiveCount":"3"}
EOF
)
PAYMENT_QUEUE_URL=$(awslocal sqs create-queue \
  --queue-name "$PAYMENT_QUEUE_NAME" \
  --attributes VisibilityTimeout=1,ReceiveMessageWaitTimeSeconds=1,RedrivePolicy="$PAYMENT_REDRIVE" \
  --query 'QueueUrl' --output text)
PAYMENT_QUEUE_ARN=$(queue_arn "$PAYMENT_QUEUE_URL")
PAYMENT_TOPIC_ARN=$(create_topic "$PAYMENT_TOPIC_NAME")
subscribe_queue "$PAYMENT_TOPIC_ARN" "$PAYMENT_QUEUE_URL" "$PAYMENT_QUEUE_ARN"

PAYMENT_REQUESTS_QUEUE_URL=$(awslocal sqs create-queue \
  --queue-name "$PAYMENT_REQUESTS_QUEUE_NAME" \
  --attributes VisibilityTimeout=1,ReceiveMessageWaitTimeSeconds=1 \
  --query 'QueueUrl' --output text)
PAYMENT_REQUESTS_QUEUE_ARN=$(queue_arn "$PAYMENT_REQUESTS_QUEUE_URL")
PAYMENT_REQUESTS_TOPIC_ARN=$(create_topic "$PAYMENT_REQUESTS_TOPIC_NAME")
subscribe_queue "$PAYMENT_REQUESTS_TOPIC_ARN" "$PAYMENT_REQUESTS_QUEUE_URL" "$PAYMENT_REQUESTS_QUEUE_ARN"

PAYMENT_REFUND_REQUESTS_QUEUE_URL=$(awslocal sqs create-queue \
  --queue-name "$PAYMENT_REFUND_REQUESTS_QUEUE_NAME" \
  --attributes VisibilityTimeout=1,ReceiveMessageWaitTimeSeconds=1 \
  --query 'QueueUrl' --output text)
PAYMENT_REFUND_REQUESTS_QUEUE_ARN=$(queue_arn "$PAYMENT_REFUND_REQUESTS_QUEUE_URL")
PAYMENT_REFUND_REQUESTS_TOPIC_ARN=$(create_topic "$PAYMENT_REFUND_REQUESTS_TOPIC_NAME")
subscribe_queue "$PAYMENT_REFUND_REQUESTS_TOPIC_ARN" "$PAYMENT_REFUND_REQUESTS_QUEUE_URL" "$PAYMENT_REFUND_REQUESTS_QUEUE_ARN"

INVENTORY_REQUESTS_QUEUE_URL=$(awslocal sqs create-queue \
  --queue-name "$INVENTORY_REQUESTS_QUEUE_NAME" \
  --attributes VisibilityTimeout=1,ReceiveMessageWaitTimeSeconds=1 \
  --query 'QueueUrl' --output text)
INVENTORY_REQUESTS_QUEUE_ARN=$(queue_arn "$INVENTORY_REQUESTS_QUEUE_URL")
INVENTORY_REQUESTS_TOPIC_ARN=$(create_topic "$INVENTORY_REQUESTS_TOPIC_NAME")
subscribe_queue "$INVENTORY_REQUESTS_TOPIC_ARN" "$INVENTORY_REQUESTS_QUEUE_URL" "$INVENTORY_REQUESTS_QUEUE_ARN"

DELIVERY_EVENTS_DLQ_URL=$(awslocal sqs create-queue --queue-name "$DELIVERY_EVENTS_DLQ_NAME" --query 'QueueUrl' --output text)
DELIVERY_EVENTS_DLQ_ARN=$(queue_arn "$DELIVERY_EVENTS_DLQ_URL")
DELIVERY_EVENTS_REDRIVE=$(cat <<EOF
{"deadLetterTargetArn":"${DELIVERY_EVENTS_DLQ_ARN}","maxReceiveCount":"3"}
EOF
)
DELIVERY_EVENTS_QUEUE_URL=$(awslocal sqs create-queue \
  --queue-name "$DELIVERY_EVENTS_QUEUE_NAME" \
  --attributes VisibilityTimeout=1,ReceiveMessageWaitTimeSeconds=1,RedrivePolicy="$DELIVERY_EVENTS_REDRIVE" \
  --query 'QueueUrl' --output text)
DELIVERY_EVENTS_QUEUE_ARN=$(queue_arn "$DELIVERY_EVENTS_QUEUE_URL")
DELIVERY_EVENTS_TOPIC_ARN=$(create_topic "$DELIVERY_EVENTS_TOPIC_NAME")
subscribe_queue "$DELIVERY_EVENTS_TOPIC_ARN" "$DELIVERY_EVENTS_QUEUE_URL" "$DELIVERY_EVENTS_QUEUE_ARN"

USER_REGISTERED_QUEUE_URL=$(awslocal sqs create-queue \
  --queue-name "$USER_REGISTERED_QUEUE_NAME" \
  --attributes VisibilityTimeout=1,ReceiveMessageWaitTimeSeconds=1 \
  --query 'QueueUrl' --output text)
USER_REGISTERED_QUEUE_ARN=$(queue_arn "$USER_REGISTERED_QUEUE_URL")
USER_REGISTERED_TOPIC_ARN=$(create_topic "$USER_REGISTERED_TOPIC_NAME")
subscribe_queue "$USER_REGISTERED_TOPIC_ARN" "$USER_REGISTERED_QUEUE_URL" "$USER_REGISTERED_QUEUE_ARN"

RESTAURANT_EVENTS_TOPIC_ARN=$(create_topic "$RESTAURANT_EVENTS_TOPIC_NAME")

NOTIFICATION_QUEUE_URL=$(awslocal sqs create-queue \
  --queue-name "$NOTIFICATION_QUEUE_NAME" \
  --attributes VisibilityTimeout=1,ReceiveMessageWaitTimeSeconds=1 \
  --query 'QueueUrl' --output text)
NOTIFICATION_QUEUE_ARN=$(queue_arn "$NOTIFICATION_QUEUE_URL")
set_queue_policy "$NOTIFICATION_QUEUE_URL" "$NOTIFICATION_QUEUE_ARN" \
  "$ORDER_TOPIC_ARN" \
  "$PAYMENT_TOPIC_ARN" \
  "$DELIVERY_EVENTS_TOPIC_ARN" \
  "$USER_REGISTERED_TOPIC_ARN" \
  "$RESTAURANT_EVENTS_TOPIC_ARN"
subscribe_queue_without_policy "$ORDER_TOPIC_ARN" "$NOTIFICATION_QUEUE_ARN"
subscribe_queue_without_policy "$PAYMENT_TOPIC_ARN" "$NOTIFICATION_QUEUE_ARN"
subscribe_queue_without_policy "$DELIVERY_EVENTS_TOPIC_ARN" "$NOTIFICATION_QUEUE_ARN"
subscribe_queue_without_policy "$USER_REGISTERED_TOPIC_ARN" "$NOTIFICATION_QUEUE_ARN"
subscribe_queue_without_policy "$RESTAURANT_EVENTS_TOPIC_ARN" "$NOTIFICATION_QUEUE_ARN"

echo "LocalStack SNS/SQS messaging resources are ready in region ${REGION}."

